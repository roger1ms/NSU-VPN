"""Thread-safe, process-local limits for authentication requests."""

import math
from collections import OrderedDict
from threading import Lock
from time import monotonic


class RateLimiter:
    def __init__(self, limit, window_seconds, max_clients=10_000):
        self.limit = limit
        self.window_seconds = window_seconds
        self.max_clients = max_clients
        self._clients = OrderedDict()
        self._lock = Lock()

    def retry_after(self, client):
        """Consume one attempt; return 0 if allowed, or seconds until retry."""
        with self._lock:
            now = monotonic()
            while self._clients:
                oldest = next(iter(self._clients))
                if self._clients[oldest][1] > now:
                    break
                self._clients.popitem(last=False)

            entry = self._clients.get(client)
            if entry is None:
                if len(self._clients) >= self.max_clients:
                    _, expires_at = next(iter(self._clients.values()))
                    return max(1, math.ceil(expires_at - now))
                entry = (0, now + self.window_seconds)
            count, expires_at = entry
            if count >= self.limit:
                return max(1, math.ceil(expires_at - now))
            self._clients[client] = (count + 1, expires_at)
            return 0
