"""Requests to a running game, over its socket."""

import contextlib
import contextvars
import json
import os
from pathlib import Path
import re
import socket

# Not ~/.mc-control, which the mod's older copies use in the player's own Minecraft.
SOCKETS = Path.home() / ".mcc"
# Java on macOS takes no longer path for a socket.
LONGEST_PATH = 102


class GameError(RuntimeError):
    """The game or the tool can't do what was asked. The message says what to do instead."""


class NotRunning(GameError):
    pass


def socket_path(game):
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]*", game):
        raise GameError(f"{game!r} can't be the name of a game. Use letters, digits, - and _.")
    path = SOCKETS / f"{game}.sock"
    too_long = len(os.fsencode(path)) - LONGEST_PATH
    if too_long > 0:
        raise GameError(f"The name {game} is {too_long} letters too long for a socket on macOS.")
    return path


# The requests that are gathered for a script instead of being sent. Other threads send theirs.
_collected = contextvars.ContextVar("collected", default=None)


@contextlib.contextmanager
def collecting():
    """Keep what is requested meanwhile in a list, and send nothing. Each answer is empty."""
    requests = []
    token = _collected.set(requests)
    try:
        yield requests
    finally:
        _collected.reset(token)


def request(op, *, game="main", account=None, timeout=25, **fields):
    """Send a request to a game and return its answer. Fields that are None are left out.

    `account` is the player who does it. It may be None if only one is online.
    """
    fields = {key: value for key, value in fields.items() if value is not None}
    if (collected := _collected.get()) is not None:
        collected.append({"op": op, **fields})
        return {}
    if account is not None:
        fields["as"] = account
    message = json.dumps({"op": op, "timeout": timeout, **fields}, allow_nan=False).encode()
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as sock:
        sock.settimeout(timeout + 5)
        try:
            sock.connect(str(socket_path(game)))
        except (FileNotFoundError, ConnectionRefusedError):
            option = "" if game == "main" else f" --game {game}"
            raise NotRunning(f"The game {game} isn't running. Start it with `mcc start{option}`.") from None
        try:
            sock.sendall(message)
            sock.shutdown(socket.SHUT_WR)
            with sock.makefile("rb") as reader:
                data = reader.read()
        except TimeoutError:
            raise GameError(
                f"The game {game} doesn't answer. Look for the reason in {log_path(game)}."
            ) from None
    if not data:
        raise GameError(f"The game {game} ended before it answered. Look for the reason in {log_path(game)}.")
    result = json.loads(data)
    if "error" in result:
        raise GameError(result["error"])
    return result


def log_path(game):
    from . import pack

    return pack.DATA / "games" / game / "client.log"
