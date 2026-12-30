"""What a player hears, sees and has, in words."""

from .link import request
from .options import between, span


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


def target(*, account=None, game="main"):
    """The block or entity under the crosshair, up to 64 blocks away, and whether the hand reaches it."""
    return request("target", game=game, account=account)


def entities(*, within=16, kind=None, limit=30, account=None, game="main"):
    """The entities around the player, the nearest first, with their text, item or block.

    `shownAt` is where a display shows its picture if that isn't its position. A click has to hit an entity's box,
    which stands on its position: for an interaction, `size` is its width and height.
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
    add("target", target, "the block or entity under the crosshair")
    command = add("entities", entities, "the entities around, with their text, item or block")
    command.add_argument("--within", type=float, default=16, metavar="BLOCKS")
    command.add_argument("--kind", help="only these, such as villager or text_display")
    command.add_argument("--limit", type=between(1, 500), default=30)
    add("inventory", inventory, "the items of the open container or the player")
    command = add("click-slot", click_slot, "click a slot by its number")
    command.add_argument("slot", type=between(0, 500))
    command.add_argument("--shift", action="store_true")
    command.add_argument("--button", type=int, choices=[0, 1, 2], default=0, help="1 is right, 2 middle")
