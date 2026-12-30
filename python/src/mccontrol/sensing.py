"""What a player hears, sees and has, in words."""

from .link import request
from .options import between, block_position, span


def chat(*, since=None, account=None, game="main"):
    """Chat, titles, subtitles and the line over the hotbar (actionbar) of the last `since` seconds, or all.

    It gives the last 20 of each kind, and how many came earlier. A text that is sent again and again is there once,
    with its last time.
    """
    return request("chat", game=game, account=account, since=since)


def hud(*, account=None, game="main"):
    """The sidebar, the boss bars, the player list as Tab shows it, and the experience.

    Lines and players are in the order in which they are drawn. What isn't there is left out: a `score` that the server
    hides, the sidebar, the boss bars, header and footer. A `score` drawn as hearts is in half hearts.
    """
    return request("hud", game=game, account=account)


def sounds(*, since=None, account=None, game="main"):
    """The sounds that the server played for the player in the last `since` seconds, or all.

    It gives the last 20, and how many came earlier of each id. One that is played again and again in the same way is
    there once, with its last time. `distance` is from the player when it was played: one with a volume of up to 1
    carries 16 blocks, others 16 times their volume. The game chooses the pitch of an explosion, so that has none.

    Sounds that the game makes up itself aren't there: the player's own steps, blocks it breaks or places, doors, and
    others that a server only sends as an event of the world.
    """
    return request("sounds", game=game, account=account, since=since)


def particles(*, since=None, account=None, game="main"):
    """The particles that the server showed the player in the last `since` seconds, or all.

    It gives the last 20, and how many came earlier of each id. What is sent again and again in the same way is there
    once, with its last time. With a `count` of 0 it is a single particle, and `spread` the direction in which it flies.
    Options stand as in a command, with a color as one number: -65536 is red.

    Particles that the game makes up itself aren't there, such as those of torches, blocks that break and potions.
    """
    return request("particles", game=game, account=account, since=since)


def target(*, account=None, game="main"):
    """The block or entity under the crosshair, up to 64 blocks away, and whether the hand reaches it."""
    return request("target", game=game, account=account)


def block(x, y, z, *, account=None, game="main"):
    """The block at a place, its light as in F3 (0 to 15, the sky's by day or night), and the lines of a sign.

    `text` has the front of a sign and `back` its other side, each only if something is written there.
    """
    return request("block", game=game, account=account, x=x, y=y, z=z)


def entities(*, within=16, kind=None, limit=30, account=None, game="main"):
    """The entities around the player, the nearest first, with their text, item or block.

    `size` is the width and height of the box, which a click has to hit. Where it applies there is also `equipment` by
    slot, `glowing`, `invisible`, `baby`, `team`, `riding` (an id) and `passengers` (ids).
    `shownAt` is where a display shows its picture if that isn't its position, on which its box stands.
    """
    return request("entities", game=game, account=account, within=within, kind=kind, limit=limit)


def inventory(*, account=None, game="main"):
    """The slots with items of the open container (`own` has the player's part of it), or of the player if none is open."""
    return request("inventory", game=game, account=account)


def click_slot(slot, *, shift=False, button=0, account=None, game="main"):
    """Click a slot by its number from `inventory`. Button 1 is the right one, 2 the middle.

    The answer is what the game expects to be in the slot and on the cursor. The server may correct it a moment later.
    """
    return request("click_slot", game=game, account=account, slot=slot, shift=shift, button=button)


def commands(add):
    command = add("chat", chat, "chat, titles and the line over the hotbar")
    command.add_argument("--since", type=span, metavar="TIME", help="such as 10s or 2m")
    add("hud", hud, "the sidebar, boss bars, player list and experience")
    command = add("sounds", sounds, "the sounds that the server played")
    command.add_argument("--since", type=span, metavar="TIME", help="such as 10s or 2m")
    command = add("particles", particles, "the particles that the server showed")
    command.add_argument("--since", type=span, metavar="TIME", help="such as 10s or 2m")
    add("target", target, "the block or entity under the crosshair")
    command = add("block", block, "the block at x y z, its light, and what a sign says")
    for axis in "xyz":
        command.add_argument(axis, type=block_position)
    command = add("entities", entities, "the entities around, with their text, item or block")
    command.add_argument("--within", type=float, default=16, metavar="BLOCKS")
    command.add_argument("--kind", help="only these, such as villager or text_display")
    command.add_argument("--limit", type=between(1, 500), default=30)
    add("inventory", inventory, "the items of the open container or the player")
    command = add("click-slot", click_slot, "click a slot by its number")
    command.add_argument("slot", type=between(0, 500))
    command.add_argument("--shift", action="store_true")
    command.add_argument("--button", type=int, choices=[0, 1, 2], default=0, help="1 is right, 2 middle")
