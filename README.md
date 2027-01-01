# WahOnAr-Metropolis

Metropolis for Minecraft 1.19.4 (Fabric), modified for the Wah On Ar server.

Métropolis is an addon for [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway):
modern railway parts — platforms, ticket vendors, turnstiles, platform screen doors, station
decoration. This fork adds the systems the server runs on top of that: cloud storage, permission
ranks, the region and immigration system, and a web panel.

## Building

Requires a JDK 17 or 21 toolchain. Gradle 8.8 does not run under JDK 25.

```bash
./gradlew build
```

The jar lands in `build/libs/`.

## Verifying

The region, permission and cloud logic has a self check that needs no game client:

```bash
./gradlew selfCheck
```

## Changelog

See [CHANGELOG.md](CHANGELOG.md). Sizes and checksums there are the files the server's `map.json`
actually serves.

## Licence

MIT — see [LICENSE](LICENSE). Upstream Métropolis is by Arrokoth233 and Radekemia, with
HQIDK, ShirahaneExpress and Yomi_307; modified by AimedOrpheus177 for Wah On Ar. Every one of
those credits stays — the modification notice is added to the original, never in place of it.
