"""LAN UDP auto-discovery beacon (:47800) and multi-NIC local IP detection helper.

AI-developed module: broadcasts a lightweight JSON discovery beacon every second so
the Android client can find the PC with one tap, even when VPN or virtual adapters
(Cloudflare WARP, Radmin VPN, VirtualBox) are present on the Windows host.
"""

from __future__ import annotations

import contextlib
import socket
import threading

from telemetry_wheel.protocol import (
    DEFAULT_CONTROL_PORT,
    DEFAULT_DISCOVERY_PORT,
    DiscoveryBeacon,
)


def compute_subnet_broadcast(lan_ip: str) -> str | None:
    """Compute a /24 subnet broadcast (e.g. 192.168.1.21 -> 192.168.1.255) for multi-NIC PCs."""
    parts = lan_ip.split(".")
    if len(parts) != 4 or parts[0] == "127":
        return None
    try:
        nums = [int(p) for p in parts]
    except ValueError:
        return None
    if any(n < 0 or n > 255 for n in nums):
        return None
    return f"{nums[0]}.{nums[1]}.{nums[2]}.255"


def detect_lan_ip() -> str:
    """Best-effort detection of the primary private LAN IPv4 address without sending traffic."""
    # Prefer real home router subnets (192.168.x.x excluding VirtualBox 192.168.56.x,
    # or 10.x.x.x) over VPN tunnels like CloudflareWARP (172.16.0.2) or Radmin (26.x).
    try:
        candidates = socket.gethostbyname_ex(socket.gethostname())[2]
        for ip in candidates:
            if ip.startswith("192.168.") and not ip.startswith("192.168.56."):
                return ip
        for ip in candidates:
            if ip.startswith("10."):
                return ip
    except OSError:
        pass

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("10.255.255.255", 1))
        ip = sock.getsockname()[0]
        if ip and not ip.startswith("127."):
            return ip
    except OSError:
        pass
    finally:
        sock.close()

    try:
        ip = socket.gethostbyname(socket.gethostname())
        if ip:
            return ip
    except OSError:
        pass
    return "127.0.0.1"


class DiscoveryBroadcaster:
    """Broadcasts a compact JSON beacon on UDP :47800 once per second for Android auto-discovery."""

    def __init__(
        self,
        control_port: int = DEFAULT_CONTROL_PORT,
        discovery_port: int = DEFAULT_DISCOVERY_PORT,
        mode: str = "ds4",
        interval_s: float = 1.0,
        broadcast_addr: str = "255.255.255.255",
    ) -> None:
        self._control_port = control_port
        self._discovery_port = discovery_port
        self._mode = mode
        self._interval_s = max(0.1, interval_s)
        self._broadcast_addr = broadcast_addr
        self._hostname = socket.gethostname() or "TelemetryWheel-PC"
        self._lock = threading.Lock()
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

    def set_mode(self, mode: str) -> None:
        with self._lock:
            self._mode = mode

    def build_payload(self) -> bytes:
        with self._lock:
            mode = self._mode
        return DiscoveryBeacon(
            host=self._hostname,
            port=self._control_port,
            mode=mode,
        ).encode()

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(
            target=self._run,
            name="TelemetryWheel-Discovery",
            daemon=True,
        )
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None:
            self._thread.join(timeout=1.0)
            self._thread = None

    def _run(self) -> None:
        lan_ip = detect_lan_ip()
        subnet_bcast = compute_subnet_broadcast(lan_ip)

        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        lan_sock: socket.socket | None = None
        try:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
            # Bind a second socket directly to the real LAN NIC so VPN adapters
            # (Cloudflare WARP, Radmin VPN, VirtualBox) don't swallow broadcasts.
            if self._broadcast_addr == "255.255.255.255" and subnet_bcast is not None:
                try:
                    lan_sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                    lan_sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                    lan_sock.bind((lan_ip, 0))
                except OSError:
                    if lan_sock is not None:
                        with contextlib.suppress(OSError):
                            lan_sock.close()
                        lan_sock = None

            while not self._stop_event.is_set():
                payload = self.build_payload()
                with contextlib.suppress(OSError):
                    sock.sendto(payload, (self._broadcast_addr, self._discovery_port))
                if lan_sock is not None and subnet_bcast is not None:
                    with contextlib.suppress(OSError):
                        lan_sock.sendto(payload, (subnet_bcast, self._discovery_port))
                    with contextlib.suppress(OSError):
                        lan_sock.sendto(payload, ("255.255.255.255", self._discovery_port))
                self._stop_event.wait(self._interval_s)
        finally:
            sock.close()
            if lan_sock is not None:
                with contextlib.suppress(OSError):
                    lan_sock.close()
