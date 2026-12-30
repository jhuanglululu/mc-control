---
name: mc-control
description: Minecraft only. Play and look through a real Minecraft 26.4.1 client from the shell or Python with the `mcc` command. Use this skill whenever a Minecraft server on this computer has to be tried as a player - join it, walk, click blocks, entities and menus, read chat, titles, inventories and entities, and take screenshots, contact sheets or films; to check with two or more players at once; or to see how a build, model, resource pack or HUD looks in Minecraft itself. In a Minecraft project, use it even when the user only says "try it in the game", "join and see if it works" or "show me what the player sees". Not for other games; Playdate games are run with `cargo pd` (pdrust skill).
---

# mc-control

This skill is for Minecraft only.

`mcc` runs a Minecraft client of its own in the background and plays it for you. It has offline accounts under any name, joins servers on this computer only, and draws only when you ask for a picture.

If `mcc --help` fails, use `uv run --project <mc-control checkout>/python mcc` in its place. `mcc COMMAND --help` has every option. Python has the same functions: `import mccontrol as mcc`.

## The working loop

```sh
mcc start                              # about 15 s, once
mcc join 25565 --as Alice              # --pack accepts the server's resource pack
mcc entities --within 16               # what is where, with names, texts and positions
mcc use --at 3.5 65 -1.5               # look there and click
mcc wait screen Shop                   # not `sleep`
mcc inventory                          # slots with number, item, name, lore
mcc click-slot 13
mcc wait chat "you bought"
mcc screenshot /path/bought.png        # then look at it with the Read tool
mcc quit                               # always, when you are done
```

- The server has to run already and accept offline players. Start it yourself if the project says how.
- Run `mcc list` first: a game may be running, and it may be another agent's. Take a name of your own then: `mcc start --game shop-test`, and `--game shop-test` with every command.
- Read first, look second: `state`, `chat`, `target`, `entities` and `inventory` are exact and cost few tokens. Take a picture to judge how something looks.
- Errors say what to do next. Read them before you try something else.
- Texts of the game itself are in Traditional Chinese (`麵包`). Go by the `item` id, such as `bread`.

## Act

- Coordinates are the world's. Yaw 0 is south, 90 west, 180 north, -90 east; pitch 90 is down.
- Aim at the middle of what you mean, not at a corner: the block at `3 64 -2` is hit at `--at 3.5 64.5 -1.5`. Eyes are 1.62 above the feet, and `use` and `attack` have the reach of a player. The answer says what was under the crosshair: check it.
- `walk-to X Z` goes straight and climbs single blocks. It finds no path and doesn't look out for lava or holes; lead it around things with several `walk-to`. A command that teleports is quicker, if the server has one.
- `attack --at X Y Z --ticks 60` digs, `use --ticks 25` draws a bow and shoots.

## Wait instead of sleeping

`wait` ends in the tick in which it is so, and fails with where the player is, what is open and what was heard.

```sh
mcc wait chat "round begins" --timeout 30    # chat, titles and action bar; counts since your last action
mcc wait screen Shop                         # part of the title; any screen without one
mcc wait no-screen
mcc wait near 27.5 67 10.5                   # after a teleport
mcc wait ticks 20
```

An answer that came before you began to wait still counts. Add `--new` if an old message could match.

## Several steps: `run`

Each `mcc` call takes about a tenth of a second. What depends on ticks belongs into a script, where the steps follow each other without a gap:

```sh
mcc run <<'END'
slot 3
use --at 25.5 67 10.5
wait chat "tower built" --timeout 5
walk-to 20.5 10.5 --sprint
target                      # answers of all steps come back with their tick
END
```

The whole script is checked before it begins. A step that fails ends it, says which line and why, and shows what the steps before it found.

## See

| Command | For | Tokens |
| --- | --- | --- |
| `screenshot OUT.png` | what the player sees now, with HUD and menus | about 1200 |
| `around OUT.png` | where things are: six labeled faces in one picture, without turning the head | about 1550 |
| `sheet OUT.png --during steps.txt --every 5` | how something happens: small pictures with their ticks | grows with the time; it is in the answer |
| `film OUT.mp4 --during steps.txt` | showing it to the user; needs ffmpeg | you can't look at it |

- Pictures wait by themselves until the world around has arrived and is drawn. Don't wait before them.
- End a `--during` script with `wait ticks 20`, or the picture ends with the last step.
- `sheet` and `film` with `--ticks 100` run beside other commands, so start them in the background and act meanwhile.
- `view --no-hud`, `--camera THIRD_PERSON_BACK` and `--fov` change the look. `mcc start --fine` has four times the pixels and full effects, for pictures of a view.

## Several accounts

One game holds several players, on the same server or on different ones. Then every command needs `--as`:

```sh
mcc join 25565 --as Alice
mcc join 25565 --as Bob
mcc run --as Alice trade.txt & mcc run --as Bob accept.txt & wait     # both at the same time
mcc entities --as Alice --kind player                                 # she sees Bob
```

- The game draws one account at a time. Changing to another one can cost a second, so take the pictures of one account together. While one is filmed, pictures of the others wait until the film is over; everything else goes on.
- All accounts in a game share one set of resource packs. For servers with different packs, start a second game with `--game`. A game takes 1.5 to 2 GB of memory; more accounts cost far less.

## When you are done

`mcc quit` ends the game with all its accounts; `mcc leave --as Bob` ends one. Do it also when your work failed. Leave games that you didn't start alone.

## What it can't do

- Join servers on other computers, or servers that check accounts (online mode).
- Play another version than 26.4.1, or start the server.
- Type into chat or a text field. `mcc command "/say hi"` sends commands.
- Hear sounds.
- Click slots in the creative inventory by number. Use `mcc click X Y`, or a command that gives the item.
