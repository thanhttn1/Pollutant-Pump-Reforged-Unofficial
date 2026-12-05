# Pollutant Pump Reforged Unofficial

Unofficial port of **Pollutant Pump** (by bright_spark) to NeoForge 1.21.1.

The pump plus a stack of pipes sucks clouds of air pollution out of the sky and pushes them into a Filter Frame from **Pollution of the Realms**.

## Requirements

* Minecraft 1.21.1, NeoForge 21.1.x
* Pollution of the Realms 9.1+ and ForgeEnderTech (both required)
* Optional: Jade, JEI, Advanced Chimneys

## Using it

Put a pump down, stack pipes on top (right-click a pipe with another pipe to add one at the top), put a Filter Frame next to the pump and give it Forge Energy. Every few seconds the pump grabs one cloud from the box around the **top pipe** and drops it into the frame. If no frame can take it, the cloud is moved to an empty block beside the pump (switchable). Break a pipe and everything above it comes down with it.

Any pipe from the `pump_pipes` tag counts as part of the tower, `adchimneys:pipe` is in there as an optional entry.

### Branch pipes

A tower only reaches the area around its top, so lower floors are out of range. Branches fix that:

* **Sneak** and right-click the side of a pipe with another pipe. The new pipe is placed next to it and the two are linked. Without sneaking you just extend the tower like usual.
* The open end of a branch is another suction point. The pump takes turns over the tower top and all branch ends, one suction per attempt.
* Branch suctions cost more: `branchEnergyPercent` of `energyPerOperation` (200 % by default) plus `branchEnergyPercentPerPipe` for every extra pipe.
* Sneak + empty hand on the side of a pipe links or unlinks it from the pipe next to it, handy for fixing a branch without breaking anything.

Pipes that sit side by side are not linked unless you sneak-place them. Chunks that aren't loaded are never touched.

## Config

`config/pollutantpumpreforgedunofficial-common.toml`

| Key | Default | What it does |
|---|---|---|
| `pumpRadius` | 5 | Horizontal range around the suction point |
| `pumpHeightRange` | 1 | Vertical range around the suction point |
| `workIntervalTicks` | 60 | Ticks between two attempts |
| `maxIdleIntervalTicks` | 240 | After a failed attempt the wait doubles up to this many ticks (set it equal to `workIntervalTicks` to turn this off) |
| `energyPerOperation` | 40 | FE per successful suction |
| `energyCapacity` | 1000 | FE the pump can hold |
| `keepEnergyWhenBroken` | false | The dropped item keeps its energy (`stored_energy` component) |
| `releaseIntoOpenAir` | true | Move clouds no filter can take to an empty block next to the pump |
| `branchPipesEnabled` | true | Linked side pipes form branches |
| `maxBranchPipes` | 64 | Most branch pipes a pump looks at |
| `branchEnergyPercent` | 200 | Cost at the nearest branch end, in % of `energyPerOperation` |
| `branchEnergyPercentPerPipe` | 10 | Extra % per further branch pipe |
| `strictDependencyCheck` | true | Stop loading with a clear message if Pollution of the Realms changed something this mod calls |

It's a common config, so on a server the server's file decides how the pump works. If you play with branch pipes, keep your client copy equal to it, otherwise the placement preview can differ from what the server does.

## Power

The pump takes plain Forge Energy and nothing can be pulled back out of it, so anything that can push FE into a block works. Cables from Modern Industrialization or NTM go through their own FE bridges, no extra glue needed.

## Addon API

Everything in `thanhttn1.pollutantpump.reforged.api` is meant to stay stable:

* `PumpPollutantSuckedEvent.Pre` (cancellable, `setAmount`) and `.Post`, posted on `NeoForge.EVENT_BUS` on the server.
* `PumpCapabilities.PUMP_STATUS`, a block capability returning `IPumpStatus`.
* `PumpTags.PUMP_PIPES`, the block tag that decides what counts as a pipe.

```java
NeoForge.EVENT_BUS.addListener((PumpPollutantSuckedEvent.Pre event) -> {
    if (event.getLevel().dimension() == Level.NETHER) {
        event.setCanceled(true); // no pumping in the Nether
    }
});
```

`Pre` can fire up to eight times for one cloud (once per usable filter side, then once per free air side), so keep handlers cheap and repeatable. `setAmount(0)` destroys the cloud.

## Compat

Optional stuff lives in `integration/compat`:

| Mod | What it does |
|---|---|
| Jade | Tooltip with state, tower top, range and cost (Jade Addons is not needed) |
| JEI | Info pages for the pump and the pipe |
| Advanced Chimneys | its pipe is an optional entry of the `pump_pipes` tag |

For a new mod, add a constant to `CompatModule` and keep its code in its own sub-package.

## Building

JDK 21.

1. Put the jars you need in `libs/` (git-ignored, don't commit them): Pollution of the Realms and ForgeEnderTech are required, Jade, JEI and Advanced Chimneys only if you want them in the dev game.
2. `./gradlew build` (Windows: `gradlew.bat build`), the jar ends up in `build/libs/`.
3. `./gradlew runClient` starts a test client.

## Credits and license

* Original mod: [Pollutant Pump](https://github.com/thebrightspark/PollutantPump) by **bright_spark**, GPLv3.
* This port: **thanhtnt2** (GitHub [@thanhttn1](https://github.com/thanhttn1)), also **GPL-3.0-only**. Full text in [`LICENSE.txt`](LICENSE.txt), and it ships inside the jar under `META-INF/`.
* It's a rewrite of the Kotlin/Forge 1.16.5 code in Java 21. Textures and models come from the original. Every file derived from it says so in its header, as GPLv3 section 5 asks.
* Not affiliated with or endorsed by bright_spark or the authors of Pollution of the Realms.
* Pollution of the Realms and ForgeEnderTech (EnderLanky, All Rights Reserved), Advanced Chimneys, Jade and JEI are not part of this repository. They're only compile and dev-runtime dependencies taken from your own `libs/` folder.
* The code in the `api` package is new work for this port. It is GPLv3 like the rest, but the author may also offer those files to other projects under other terms.
* The Gradle project files come from the NeoForged MDK, see [`TEMPLATE_LICENSE.txt`](TEMPLATE_LICENSE.txt) (MIT).
