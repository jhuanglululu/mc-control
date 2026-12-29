"""Moves that aim at a place. The game decides in each tick where to look and what to press."""

from .link import request
from .options import between, coordinate


def look_at(x, y, z, *, account=None, game="main"):
    """Turn the head so that this point is under the crosshair."""
    return request("look_at", game=game, account=account, at=[x, y, z])


def walk_to(x, z, *, sprint=False, timeout=60, account=None, game="main"):
    """Walk straight to a place, and end within 0.3 blocks of it, standing still.

    It climbs single blocks, and fails with the position if something else is in the way: it finds no path. The
    middle of the block 64 14 is 64.5 14.5.
    """
    return request(
        "walk_to",
        game=game,
        account=account,
        timeout=timeout + 10,
        x=x,
        z=z,
        sprint=sprint,
        seconds=timeout,
    )


def use(*, at=None, ticks=1, account=None, game="main"):
    """Press the right mouse button in the world and hold it for some ticks.

    `at` is a point x y z to aim at first and for as long as it is held. The click comes one tick after the first
    aim, as the server only then knows where the player looks. The answer has what was under the crosshair.
    """
    return request("use", game=game, account=account, at=at, ticks=ticks)


def attack(*, at=None, ticks=1, account=None, game="main"):
    """Press the left mouse button in the world and hold it for some ticks, as `use` does with the right one.

    Holding digs a block. An entity is hit once for each attack, however long it is held.
    """
    return request("attack", game=game, account=account, at=at, ticks=ticks)


def commands(add):
    command = add("look-at", look_at, "turn the head to a point")
    for axis in "xyz":
        command.add_argument(axis, type=coordinate)
    command = add("walk-to", walk_to, "walk straight to a place; it finds no path")
    for axis in "xz":
        command.add_argument(axis, type=coordinate)
    command.add_argument("--sprint", action="store_true")
    command.add_argument("--timeout", type=between(1, 500), default=60)
    for name, run, help in [
        ("use", use, "right click in the world, or hold it"),
        ("attack", attack, "left click in the world, or hold it to dig"),
    ]:
        command = add(name, run, help)
        command.add_argument(
            "--at", type=coordinate, nargs=3, metavar=("X", "Y", "Z"), help="aim there first"
        )
        command.add_argument("--ticks", type=between(1, 200), default=1, help="how long to hold it")
