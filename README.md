# WahOnAr-Metropolis

Metropolis for Minecraft 1.19.4 (Fabric), modified for the Wah On Ar server.

Métropolis is an addon for [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway):
modern railway parts — platforms, ticket vendors, turnstiles, platform screen doors, station
decoration. From `20.3.0` onward, this fork serves as the standalone railway and domestic ticketing
core for **EMTR 3.3.1** (while remaining backwards-compatible with vanilla MTR 3 via
`MetropolisMixinPlugin`):

- **EMTR 3.3.1 ticketing & fare integration**: `MtrFareUtil`, `mtr_balance` integration, legacy IC
  card NBT balance migration, creative IC card & exit tickets, fare adjustment anti-bypass checks,
  and `EmtrApi` live arrival countdowns (safely hidden on vanilla MTR 3).
- **Domestic multi-modal ticket vendors**: local airplane & ferry ticket vendor
  (`TransportMode.AIRPLANE` / `BOAT`, with dedicated flight and ferry ticket items) and cable car
  ticket vendor (`TransportMode.CABLE_CAR` with single, round-trip, and day-pass tickets), all with
  inventory-full protection.
- **0.7.3 station & trackside blocks**: half-height platform screen doors (standard and glass) and
  fences, semi-auto small doors, slim platform blocks, strip/point blind paths, train stop signs,
  signal sign pillars, and color-coded turnstiles (Standard blue, IC-only pink-purple, Transfer
  yellow) with always-open green-arrow mode.
- **Optional DLC hooks (`team.dovecotmc.metropolis.api`)**: zero dependency on `WahOnAr-Border`.
  When `WahOnAr-Border` (`>= 1.1.0`) is installed, it registers `RegionResolver`,
  `InternationalTicketFilter`, `TurnstileTapHook` (including phone local e-ticket taps on standard
  turnstiles), checked international ticket protection, and vendor route/station hiding hooks; when
  absent, all hooks remain inactive and currency defaults to `$`.
- **Configuration & localization**: configurable `danger_items`, `currency_item` (default
  `minecraft:emerald`), and `max_fare` (default `128`), with five languages (`zh_hk`, `zh_tw`,
  `zh_cn`, `en_us`, `ja_jp`).

> **Note**: Cloud storage, permission ranks, the region and immigration system, passport/e-Channel
> gates, co-location checkpoints, international ticketing, the web panel, and `selfCheck` were
> split out in `20.2.5` into the companion expansion mod **WahOnAr-Border** (which depends one-way
> on `metropolis >= 20.3.0`).

## Requirements

- Minecraft `1.19.4` (Fabric)
- Fabric Loader `>= 0.14.9` (built against `0.18.4`) & Fabric API `0.87.2+1.19.4`
- **EMTR 3.3.1** (Build 41 / Build 42) + ENTE 1.4.30, or vanilla **MTR 3** (`>= 1.19.4-3.2.2`)

## Building

Requires a JDK 17 or 21 toolchain. Gradle 8.8 does not run under JDK 25.

```bash
./gradlew clean build
```

The jar lands in `build/libs/`.

## Changelog

See [CHANGELOG.md](CHANGELOG.md).

## Licence

MIT — see [LICENSE](LICENSE). Upstream Métropolis is by Arrokoth233 and Radekemia, with
HQIDK, ShirahaneExpress and Yomi_307; modified by AimedOrpheus177 and solar0798/PointedBuckle18 for
Wah On Ar. Every one of those credits stays — the modification notice is added to the original,
never in place of it.
