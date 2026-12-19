# Pollutant Pump Reforged Unofficial

Unofficial port of **Pollutant Pump** (originally by bright_spark) for Minecraft 1.21.1 on NeoForge.

Put a stack of pipes on a Pollutant Pump, give it Forge Energy, and it pulls air pollution clouds from **Pollution of the Realms** down into an adjacent Filter Frame, a Mekanism chemical tank or tube, a custom addon sink, or back into open air.

## Requirements

* Minecraft `1.21.1` and NeoForge `21.1.72+` (built against `21.1.265`)
* **Pollution of the Realms** `9.1.x` and **ForgeEnderTech** `12.1.x` (both required)
* Optional integrations: **Mekanism** `10.7+`, **Advanced Chimneys**, **Jade**, **JEI**

## How it works

### Tower, branches, and scheduling

* Place a **Pollutant Pump**, stack **Pump Pipes** on top (right-click any pipe with another pipe to add a segment at the top), place a destination beside the pump, and supply Forge Energy.
* **Branch pipes**: sneak-place a pipe against another pipe to link them sideways. Every open branch end becomes an extra suction head, so one pump can clear multiple rooms or floors.
* **Smart head scheduling**: on each work interval, the pump rotates across the tower top and every open branch end until it finds a head with pollution to pull, skipping clean chunk sections via palette checks. Idle backoff only ramps up when every head comes up empty.
* **Branch cost & anti-starvation**: pulling from a branch end costs `branchEnergyPercent` of `energyPerOperation` (200% by default) plus `branchEnergyPercentPerPipe` (10%) per extra pipe from the tower. If power is trickling in, `branchAntiStarvationLimit` (default 4) caps consecutive cheaper pulls so the buffer saves up for higher-cost branch heads instead of starving them.
* **Multi-pump safety**: branch walks stop at other pumps' vertical towers, so connecting two pipe networks won't steal heads across pumps.
* **Breaking & wrenches**: breaking a pipe in survival collapses straight vertical pipes above it (stopping at horizontal branch junctions, other mods' pipes, or protected areas) and drops them at your feet; bare-hand breaks don't collapse the column. Any `#c:tools/wrench` item rotates a pump, toggles a pipe's side arm on click, or dismantles a single pump/pipe when sneaking.
* **Redstone & comparators**: a redstone signal pauses suction (toggleable via `redstoneControlEnabled`). A comparator reads the pump's FE fill level (`0..15`). Both pumps and pipes resist pistons (`PushReaction.BLOCK`).

### Suction and destinations

* Each suction grabs either a stationary `AbstractGas` block or (when enabled and no stationary block is nearby) a moving `GasEntity` cloud within `pumpRadius` (X/Z) and `pumpHeightRange` (Y).
* **Partial absorption**: AdPother clouds carry 1 to 3 units (`LIGHT`, `MEDIUM`, `HEAVY`). If a Filter Frame or chemical tank only has room for part of a cloud, the pump transfers what fits and trims the cloud's density via `Pollutant.spend(...)` instead of rejecting it or dumping it.
* **Destination priority** (horizontal neighbors only, never loading unloaded chunks):
  1. Active, non-waterlogged **AdPother Filter Frames** (`FilterFrame.isActive`).
  2. Blocks exposing `PumpCapabilities.POLLUTANT_DESTINATION` (addon sinks) or registered external resolvers (such as **Mekanism** chemical handlers).
  3. Empty air beside the pump, if `releaseIntoOpenAir` is true (never re-releasing a cloud that was already sitting right beside the pump).

### Architecture (v2.0.0)

```mermaid
flowchart TD
    BE["PumpBlockEntity (Server Tick)"] -->|"Redstone / FE / Dirty Tower Check"| Sched["HeadRotation Scheduler<br/>(Scan-until-hit + Anti-Starvation)"]
    BE -->|"Topology Refresh"| Topo["PipeTower & BranchNetwork<br/>(Multi-pump boundary, no chunk loads)"]
    Topo -->|"Tower Top + Branch Heads"| Sched
    Sched -->|"Selected Head & Cost"| Scan["ScanVolume + ShuffledBoxScan<br/>(Palette skip, stationary gas + GasEntity)"]
    Scan -->|"Candidate Cloud"| EventPre["PumpPollutantSuckedEvent.Pre<br/>(Single-fire, clamped amount)"]
    EventPre -->|"Accepted"| Sinks["Destination Pipeline (4 Horizontal Sides)"]
    Sinks --> Sink1["1. AdPother FilterFrame<br/>(Active check + Partial fill)"]
    Sinks --> Sink2["2. IPollutantDestination Capability<br/>& External Resolvers (Mekanism Chemical)"]
    Sinks --> Sink3["3. Open Air Release<br/>(If enabled)"]
    Sink1 & Sink2 & Sink3 -->|"Revalidate, Consume FE & Persist"| Commit["Commit Sink + gas.spend()"]
    Commit --> EventPost["PumpPollutantSuckedEvent.Post"]
```

## Optional mod integrations

All optional integrations stay isolated and only load when their mod is installed:

* **Mekanism (`10.7+`)**: pumps can output captured pollutants straight into adjacent `IChemicalHandler` blocks (Chemical Tanks, Pressurized Tubes, machines). Defaults are `adpother:sulfur` -> `25 mB` `mekanism:sulfur_dioxide` per unit and `adpother:carbon` -> `5 mB` `mekanism:carbon` per unit, plus `mekanismCustomMappings` for custom `UserGas` or addon chemicals. Whole-unit math guarantees partial mB is never wasted. Also registers `Capabilities.CONFIGURABLE` so the Mekanism Configurator rotates/dismantles pumps and toggles/dismantles pipe arms.
* **Advanced Chimneys**: `adchimneys:pipe` is an optional entry in `#pollutantpumpreforgedunofficial:pump_pipes`, stacks cleanly on top of Pump Pipes (including grated top segments), links to branch arms, and notifies pumps immediately when placed or broken.
* **Jade**: shows live pump status (`Working`, `Idle`, `No tower`, `Output blocked`, `Paused by redstone`), range, cost, branch count, open-air warnings, and (while sneaking) branch head coordinates plus adjacent Filter Frame fill / chemical sink readiness. Works for any third-party block exposing `PumpCapabilities.PUMP_STATUS`. Also adds a Pipe tooltip showing its role (`Tower Top`, `Branch Head`, conduit, or unconnected), suction cost, and linked pump on sneak.
* **JEI**: adds a **Pollutant Pumping** recipe category listing all registered AdPother pollutants (including custom `UserGas`), their Filter Frame materials and byproducts, and Mekanism chemical outputs when enabled. Registers the pump and pipe as catalysts, adds search aliases (`pollution`, `scrubber`, `chimney`, `smoke`, `filter`, `adpother`), and keeps info pages for both blocks.

## Configuration

Stored in `config/pollutantpumpreforgedunofficial-common.toml` (also editable from the in-game Mods config screen). On multiplayer servers, `branchPipesEnabled` is synced to clients on login and config reload so placement previews stay in sync.

* **Range & timing**: `pumpRadius` (`5`, `1..16`), `pumpHeightRange` (`1`, `0..8`), `workIntervalTicks` (`60`), `maxIdleIntervalTicks` (`240`, set equal to `workIntervalTicks` to disable backoff).
* **Energy & behavior**: `energyPerOperation` (`40`), `energyCapacity` (`1000`), `keepEnergyWhenBroken` (`false`), `releaseIntoOpenAir` (`true`), `suckMovingGasEntities` (`true`), `redstoneControlEnabled` (`true`).
* **Branches**: `branchPipesEnabled` (`true`), `maxBranchPipes` (`64`, `1..512`), `branchEnergyPercent` (`200`), `branchEnergyPercentPerPipe` (`10`), `branchAntiStarvationLimit` (`4`, `0` disables reservation).
* **Mekanism**: `mekanismCompatEnabled` (`true`), `mekanismSulfurMbPerUnit` (`25`), `mekanismCarbonMbPerUnit` (`5`), `mekanismCustomMappings` (`[]`, entries formatted as `pollutant_id=chemical_id=mb`).
* **Safety**: `strictDependencyCheck` (`true` — fails startup cleanly if AdPother changes a required signature; `false` logs an error and disables suction without crashing ticks).

## Addon API (v2.0.0)

Everything in `thanhttn1.pollutantpump.reforged.api` is public API with zero references to internal classes:

* `PumpCapabilities.PUMP_STATUS` -> `IPumpStatus` (`OperationState`, tower top, range, FE, branch heads/costs, truncation flag).
* `PumpCapabilities.POLLUTANT_DESTINATION` -> `IPollutantDestination` (`acceptsPollutant`, `receivePollutant`, `isReady`) so any block can act as a pollutant sink next to a pump.
* `PumpPollutantSuckedEvent.Pre` (cancellable; `setAmount` clamped to `0..carriedAmount`; fires once per candidate cloud) and `.Post` (fires after world update and FE deduction; `Destination` values: `FILTER_FRAME`, `CHEMICAL_HANDLER`, `CUSTOM`, `OPEN_AIR`).
* `PumpTags.PUMP_PIPES` (`pollutantpumpreforgedunofficial:pump_pipes`) and `PumpTags.WRENCHES` (`c:tools/wrench`).

```java
NeoForge.EVENT_BUS.addListener((PumpPollutantSuckedEvent.Pre event) -> {
    if (event.getLevel().dimension() == Level.NETHER) {
        event.setCanceled(true);
    }
});
```

## Building

Requires JDK 21.

1. Place required jars in `libs/` (git-ignored): Pollution of the Realms and ForgeEnderTech. Optional dev jars: Mekanism, Advanced Chimneys, Jade, JEI.
2. Run `./gradlew build` (`gradlew.bat build` on Windows); the jar is written to `build/libs/`.
3. Run `./gradlew test` for unit tests or `./gradlew runClient` for a test client.

## Credits and license

* Original mod: [Pollutant Pump](https://github.com/thebrightspark/PollutantPump) by **bright_spark** (GPLv3).
* This port: **thanhtnt2** (GitHub [@thanhttn1](https://github.com/thanhttn1)), licensed under **GPL-3.0-only** ([`LICENSE.txt`](LICENSE.txt), bundled in `META-INF/`).
* Not affiliated with or endorsed by bright_spark or EnderLanky. External jars in `libs/` are never redistributed.
* Gradle template derived from NeoForged MDK ([`TEMPLATE_LICENSE.txt`](TEMPLATE_LICENSE.txt), MIT).
