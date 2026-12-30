# mc-control

`mcc` lets programs, and above all coding agents, play Minecraft and see it: a real 26.4.1 client that runs in the background on macOS, takes commands from a shell or Python, and draws only when somebody wants a picture. It is made for developing servers, on the computer they run on.

```sh
mcc start
mcc join 25565 --as Alice
mcc walk-to 1.5 0.5
mcc use --at 3.5 64.5 -1.5
mcc wait screen Chest
mcc inventory
mcc screenshot chest.png
mcc quit
```

## Install

It needs:

- macOS, [uv](https://docs.astral.sh/uv/), and JDK 25 where Oracle's installer puts it
- the [Modrinth app](https://modrinth.com/app), in which an instance of Minecraft 26.4.1 with the Fabric loader of `python/src/mccontrol/files/modrinth.index.json` was started once. mc-control reads the game files that the app has downloaded, and leaves its instances and accounts alone.
- ffmpeg, only for `mcc film`

```sh
python3 mod/build.py                   # the mod, which isn't in git
uv tool install --editable ./python      # the mcc command
```

The build downloads the other mods. For coding agents, copy `skill/mc-control` to where your agent looks for skills.

## A short tour

`mcc --help` lists the commands and `mcc COMMAND --help` explains one. In Python they are functions of the same names: `import mccontrol as mcc; mcc.walk_to(1.5, 0.5, sprint=True)`.

**Act.** `walk-to` walks straight to a place. `look-at`, `use` and `attack` aim at a point and click. `move` holds any inputs, `click-slot` and `click` use menus. `say` writes to the chat, `type` and `key` into signs, anvils, books and dialogs.

**Read.** `state`, `chat`, `target`, `entities` and `inventory` answer in JSON, with the texts and items of displays and the lore of items. `hud` has the sidebar, boss bars and player list, `sounds` and `particles` what the server played, `block` a block with its light or sign, and `complete` the server's suggestions for a command.

**Wait.** `mcc wait chat "you won"`, `wait screen Shop`, `wait near 0 64 0`, `wait hud "Time left: 10"` and `wait sound note_block.bell` end in the tick in which it is so.

**Do it in one go.** `mcc run steps.txt` does one command per line, back to back in the game's ticks.

**See.** `screenshot` waits until the world is drawn, and writes position, time and target over the picture. `view --hitboxes --chunk-borders` adds the lines of F3+B and F3+G. `around` puts all six directions into one picture, without turning the player's head. `sheet` shows what happens over some ticks as small pictures on one, `film` as an MP4:

```sh
mcc sheet door.png --every 5 --during steps.txt
```

**Together.** One game holds several accounts at once: `mcc join 25565 --as Bob`, and then `--as` with each command. They play at the same time and see each other. `mcc lag 200 --as Bob` makes the server feel far away for one of them.

## How it works

`mod/` is a Fabric mod that takes requests over a Unix socket which only your user can open. It gives each account a turn in every round of the game's loop, and leaves out drawing in all rounds that no picture needs. `python/` has the `mcc` command, starts the game and holds the list of mods it runs with. `skill/` tells agents how to work with it.

## Work on it

```sh
python3 mod/build.py                   # after each change in mod/; start the game again after it
cd python && uv run pytest && ruff check
```

`mod/build.py` compiles with plain javac against the game and mods that are there. Set `JDK25` for a JDK in another place.

## Limits

- Only Minecraft 26.4.1, and only on macOS.
- Only servers on this computer that let offline players in. An account that a server sends elsewhere does nothing more there.
- `walk-to` finds no path.
- The accounts of a game share one set of resource packs, and one set of tags for blocks and items. Use another game (`--game NAME`) for a server that differs.
- One account is drawn at a time: while one is filmed, pictures of the others wait.
- A game takes 1.5 to 2 GB of memory.
