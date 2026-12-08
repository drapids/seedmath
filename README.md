<p align="center">
  <img src="docs/banner.png" alt="seedmath" width="100%">
</p>

seedmath figures out a world's seed from the structures you walk past. i made it for small realms and servers with friends, where you want the seed for chunkbase or a seed map but you don't have op.

seedcrackerx wants you to find like 20 structures. seedmath usually needs 3 or 4.

## what it does

- scans chunks while you play, nothing to set up
- a small overlay in the corner shows how close it is and what to go look for
- sends the seed in chat once when it gets it, click it to copy
- remembers every seed it cracks so it never redoes a world
- in singleplayer it already knows the seed so it just shows it

## what counts

it needs 34 bits worth of structures. roughly:

| structure | bits |
| --- | --- |
| pillager outpost | ~11.5 |
| village | ~9.4 |
| ruined portal | ~9.3 |
| desert temple, jungle temple, swamp hut | ~9.2 |
| shipwreck | ~8.6 |
| buried treasure | ~6.6 |

3 outposts are enough on their own, otherwise it's usually 4 structures. the overlay tells you what spawns in the biome you're standing in so you know where to go.

## commands

| command | what it does |
| --- | --- |
| `/seed` | shows the seed, click to copy |
| `/goaway` | hides the overlay for this world, run it again to bring it back |
| `/seedmath corner` | moves the overlay to the next corner |

there's also a seed line in f3.

## install

needs minecraft 26.3, fabric loader 0.20.1 or newer, fabric api and java 25. grab the jar from [releases](../../releases) and drop it in your mods folder.

it's client side only, the server doesn't need anything.

## how it works

every structure type gets placed by a random roll for each region of the world, and that roll comes from the seed. so when seedmath sees where a structure actually ended up, it knows what the roll was, and that rules out most seeds.

it spots structures by checking the blocks around chests, bells, banners and obsidian against the game's own structure files. once it has enough, it searches the bottom 48 bits of the seed on low priority background threads so the game doesn't lag, then checks the top 16 bits against the hashed seed every server already sends your client. it never asks the server for anything.

cracking should take under a minute once it has enough structures.

## heads up

- it's meant for servers with friends. don't use it somewhere the owner wants the seed kept secret
- modded worldgen or datapacks that move structures around will throw it off
- if it seems stuck, check `latest.log` for `almost matched` lines, they say what it nearly recognized

## building

```
./gradlew build
```

the jar ends up in `build/libs`. needs java 25.

---

made by mason arcieri. mit license.
