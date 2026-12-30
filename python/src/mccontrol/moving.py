"""What a player does with keys, mouse and commands."""

from .link import request
from .options import between, coordinate

INPUTS = "forward back left right jump sneak sprint attack use pick swap inventory drop players".split()


def look(yaw, pitch, *, account=None, game="main"):
    """Turn the head. Yaw 0 is south and -90 east, pitch 90 is down."""
    return request("look", game=game, account=account, yaw=yaw, pitch=pitch)


def move(*keys, ticks=1, account=None, game="main"):
    """Hold several inputs together for this many ticks.

    `players` is Tab, which shows the player list in pictures as long as it is held.
    """
    return request("move", game=game, account=account, keys=keys, ticks=ticks)


def stop(*, account=None, game="main"):
    """Let go of all that is held, and end the scripts that go on."""
    return request("stop", game=game, account=account)


def slot(slot, *, account=None, game="main"):
    """Hold the item in this slot of the hotbar, 1 to 9."""
    return request("slot", game=game, account=account, slot=slot)


def command(command, *, account=None, game="main"):
    """Send a slash command."""
    return request("command", game=game, account=account, command=command)


def commands(add):
    command_ = add("look", look, "turn the head; yaw 0 is south, -90 east, pitch 90 is down")
    command_.add_argument("yaw", type=coordinate)
    command_.add_argument("pitch", type=between(-90, 90, float))
    command_ = add("move", move, "hold inputs together, also attack or use")
    command_.add_argument("keys", nargs="+", metavar="input", choices=INPUTS, help=", ".join(INPUTS))
    command_.add_argument("--ticks", type=between(1, 200), default=1)
    add("stop", stop, "let go of all that is held, and end a script", step=False)
    add("slot", slot, "hold the item in this slot of the hotbar").add_argument("slot", type=between(1, 9))
    add("command", command, "send a slash command").add_argument("command")
