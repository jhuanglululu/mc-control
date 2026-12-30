"""Players joining and leaving servers on this computer."""

import time

from .link import GameError, request
from .options import between


def join(port, account, *, pack=False, timeout=60, game="main"):
    """Log in to a server on this computer as this offline player, and wait until it can play.

    `pack` accepts the server's resource pack.
    """
    return request("join", game=game, account=account, timeout=timeout, port=port, pack=pack)


def leave(*, account=None, game="main"):
    return request("leave", game=game, account=account)


def state(*, account=None, game="main"):
    """Where the player is, how it is, what it holds, and which screen is open with what to click.

    `velocity` is how far the last tick moved it, in blocks. `speed` is its attribute for walking, 0.1 as a rule. An
    effect's `level` is 2 for II. `air` is in ticks, and is there only if some is missing.
    """
    return request("state", game=game, account=account)


def lag(ms, *, account=None, game="main"):
    """Make the server feel far away: each round trip takes this many milliseconds longer, half in each direction.

    It holds for this player until it leaves, also when a server sends it on to another one. 0 ends it.
    """
    return request("lag", game=game, account=account, ms=ms)


def wait_for(predicate, timeout=45, *, account=None, game="main"):
    """Wait until the predicate accepts a state, and return that state."""
    deadline = time.monotonic() + timeout
    while True:
        info = state(account=account, game=game)
        if predicate(info):
            return info
        if time.monotonic() >= deadline:
            raise GameError(f"Not so after {timeout} s. The last state: {info}")
        time.sleep(0.1)


def commands(add):
    command = add("join", join, "log in to a server on this computer", account="required", step=False)
    command.add_argument("port", type=int)
    command.add_argument("--pack", action="store_true", help="accept the server's resource pack")
    command.add_argument("--timeout", type=int, default=60)
    add("leave", leave, "log out", step=False)
    add("state", state, "position, health, effects, item, open screen and what to click there")
    add("lag", lag, "make the server feel far away").add_argument(
        "ms", type=between(0, 5000), help="added to each round trip; 0 ends it"
    )
