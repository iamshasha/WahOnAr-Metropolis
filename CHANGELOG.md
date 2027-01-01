# Changelog

The Wah On Ar build of Metropolis, from the version this server started on. Sizes and checksums are the files `map.json` actually serves.

## 20.3.0

### Added

- **Optional Border hooks (`BorderApiRegistry`).** With no WahOnAr-Border installed every hook stays inert and vendors, turnstiles and fare adjustment machines behave as they did, money symbol `$`. With Border loaded: `RegionResolver` (region, home country and money symbol for a position), `InternationalTicketFilter` (vanilla MTR/EMTR gates and the local, IC and transfer turnstiles never accept an international ticket — tapping one is refused and points at the international gates), `TurnstileTapHook` (the add-on can join the tap flow), `checkedIntlTicketChecker` (a checked-in international ticket cannot be mistaken for an unchecked one), and `hiddenVendorRouteChecker` / `hiddenVendorStationChecker` (the add-on hides specific routes and stations per region or station, and a purely domestic vendor hides non-local stations, foreign-only routes and the station it stands in).
- **Airplane, ferry and cable-car ticket vendors.** The airplane and ferry vendors filter local `TransportMode.AIRPLANE` / `BOAT` routes at a single fare (no cabin or ticket class), keeping the `mtr_balance` debit and the inventory-full protection (`info.metropolis.inventory_full`). The cable-car vendor filters `TransportMode.CABLE_CAR` routes and sells a single, a return (`remaining_rides = 2`, collected on the way back) and a same-day unlimited tourist pass that expires the next day.
- **Live departures.** `EmtrApi.server(level)` supplies platform, gate and berth names and the next-departure countdown; on a plain MTR 3 environment it hides itself.

### Fixed

- **Fare adjustment could be walked around.** `FareAdjPaymentScreen` / `FareAdjScreenNoTicket` and `MtrFareUtil` now verify the actual debit and keep the balance in sync, and with the add-on loaded a plain ticket cannot be fare-adjusted out of another home country — the player is sent to a border service point instead.
- **The security door names what it caught.** It still runs the single ungraded `dangerItems` list; the alarm now says which item triggered it.
- **Vendor and fare packets are now server-authoritative.** Every buy, fare-adjust and card-charge packet (`BUY_IC_CARD_CONFIRM`, `BUY_SINGLE_TICKET_CONFIRM`, `BUY_SPECIAL_TICKET_CONFIRM`, `FARE_ADJ_CLOSE`, `TICKET_VENDOR_RESULT`, `TICKET_VENDOR_CLOSE`, `OPEN_CARD_CHARGE_MENU`, `CARD_CHARGE_CONFIRM`, `CARD_REFUND_CONFIRM`) now checks the 8-block operating distance, that the output slot is empty, the server-calculated fare and an item whitelist before anything is granted, keeping the 1:1 currency ratio and the Border hooks intact; train-stop-sign changes (`C2S_TRAIN_STOP_SIGN_CHANGES`) likewise check distance and the `BlockTrainStopSign.INDEX` range (0..32), and the cable-car day pass (`ticketKind == 5`) no longer gets its destination label overwritten with the origin station name. The completed `mineable/pickaxe.json` now lists 101 registered station and vendor blocks (0.7.3 doors incl. glass, fences, slim platforms, blind paths, stop/sign blocks, multi-mode vendors) with no duplicates or invalid ids.

### Changed

- **Turnstile colours and the open mode.** The local family keeps its own colours — normal (blue), IC-only (pink-purple) and transfer (yellow) — none of them used by the Border add-on's international gates, and a turnstile can now sit in an always-open mode showing only the green arrow while still judging passage.
- **Old IC cards hand their balance over.** A pre-20.2.1 card carrying its own NBT `balance` moves that balance into the player's `mtr_balance` on first use and zeroes itself, so it cannot be claimed twice.
- **Creative inventory grouping and vendor sync.** Turnstiles, vendors/fare machines and 0.7.3 station blocks are grouped separately in the creative inventory, and `TicketVendorScreen2`, `TicketVendorScreenBuyIC`, `CardChargeScreen` and both sides of `MetroServerNetwork` / `MetroClientNetwork` run one sync flow, closing the debit-versus-display gap. The 20.2.2–20.2.5 builds in between were EMTR 3.3.1 adaptation and the preparation for splitting the border systems out; 20.3.0 v11 is the build this entry describes.

- **Configuration and localization.** `MetroConfig` exposes `danger_items`, `currency_item` (default `minecraft:emerald`) and `max_fare` (default 128), with five languages maintained (`zh_hk`, `zh_tw`, `zh_cn`, `en_us`, `ja_jp`).

### By version

- **20.2.2 — EMTR 3.3.1 fare integration.** `MtrFareUtil` and the `MixinTicketSystem`, `MixinTicketMachineScreen` and `MixinPacketTrainDataGuiServer` mixins tie fares to EMTR 3.3.1 routes and the `mtr_balance`; the ticket-vendor, card-charge and fare-adjustment screens and their packets were reworked around that, and the transfer turnstile gained its card eject/retract animation (`TurnstileBlockEntityRenderer`).
- **20.2.3 — Metropolis 0.7.3 station blocks ported.** Half-height platform doors (including the glass variant) and fences with their controllers and renderer, the semi-auto small doors and fences, slim and standard platform blocks, and strip/point blind-path tiles, the train-stop sign and its screen, signal sign pillars and `AccessorBlockRenderDispatcher` came over from 0.7.3.
- **20.2.4 — dual-core compatibility.** `MetropolisMixinPlugin` detects EMTR 3.3.1 versus plain MTR 3 and loads the matching mixins, so one jar runs on either core; ticket-vendor and fare-machine block-entity renderers and the placement preview HUD (`MetroBlockPlaceHud`) were strengthened, with fluorescent-lamp and emergency-awning-pillar details fixed.
- **20.2.5 — the border systems split out.** Everything international — border gates, ID cards, region stamps and bans, rank permissions, the immigration web panel and cloud storage — moved to the separate WahOnAr-Border add-on (1.0.0), leaving Metropolis a zero-dependency core with no file overlap.
- **20.3.0 v07–v10.** v07–v08 added `TurnstileTapHook` (letting Border phone e-tickets tap standard turnstiles) and hardened the always-open green-arrow turnstile and the no-ticket fare-adjustment flow against cross-country bypass; v09 added the hidden-vendor-route/station checkers and the checked-international-ticket guard; v10 (this build) reworked fare calculation and debit verification in `MtrFareUtil`, `FareAdjPaymentScreen`, `TicketVendorScreen2`, `TicketVendorScreenBuyIC` and `CardChargeScreen`, and aligned `MetroServerNetwork` / `MetroClientNetwork` transaction replies so balances no longer drift between screens.
- **20.3.0 v11.** Completes `mineable/pickaxe.json` to 101 registered entries (0.7.3 half-height doors incl. glass variant, fences, slim platforms, blind paths, stop/sign blocks and the multi-mode vendors; no duplicates or invalid ids), tightens train-stop-sign and all vendor/fare/card-charge packets with the 8-block distance check and server-authoritative pricing/whitelist described above, and fixes the cable-car day-pass destination label (`ticketKind == 5`).

`Metropolis-fabric-wahonar-modified-1.19.4-20.3.0.jar` · 831,313 B · `sha256 0befd645690c2457b795c77ae0dbc8b1dce5a8b2137f7fb5e1a5a6349cd657af`

## 20.2.1

### Fixed

- **The cloud window's controls drew on top of the hotbar, and its rename box hung off the bottom of
  the screen.** Reported as [#1](https://github.com/iamshasha/WahOnAr-Metropolis/issues/1). 20.2.0 put
  a tab strip 17 pixels above the panel and two rows of controls 43 pixels below it, around a panel
  222 pixels tall. That is 282 pixels of interface height, and the game only ever guarantees 240. The
  layout had a fallback for not fitting — pin the rows to the bottom edge — and all that did was move
  the overlap somewhere worse, straight over the player's own hotbar slots, with the rename box past
  the edge of the screen entirely. Nothing sits below the panel any more. Sort and a new Manage button
  live in the panel's own title row, and everything else moved behind Manage. The window is 239 pixels
  now, inside the guarantee, so there is no short screen left for it to fall off.
- **The share button no longer floats beside the window.** It sat 2 pixels to the right of the panel,
  which on a screen with an item list mod open put it underneath that list. It is part of the Manage
  panel now.

### Changed

- **Manage holds what used to be spread around the window.** Renaming and deleting the open tab,
  sort, sort all, the auto-sort toggle, and both share lists, in three columns over the window rather
  than a screen of its own — so opening it still never closes the container. Sharing still applies
  locally first and reconciles with the server's reply.
- **The layout rule is a function with a test behind it, not arithmetic inlined in a screen.** The
  self check now runs it at every interface height from 240 to 2000 and holds that the tab strip
  stays on screen and the panel bottom never leaves it. That is what takes the assertion count from
  90 to 3613: it is one loop, not new ground covered, and it is there because this exact bug shipped
  once already.

`Metropolis_20.2.1.jar` · 773,712 B · `sha256 3b54d7d9945d159b973932d8d6de1c4c5e1c63a37752bf7713749e9fa9e14801`

## 20.2.0

### Added

- **Region areas, owned by the mod instead of a command block chain.** The chain the server has been running — an area selector stamping a short lived `<CODE>INAREA` tag, a chain reading it back, playing a sound and a title, adding `IN<CODE>`, then sweeping the temporary tags away — is now one sweep inside the mod. `/metro_area add <region> <x y z> <dx> <dy> <dz>` takes the same origin-and-size shape the selector did, so an existing volume ports across unchanged: `246 77 867` with `dx 0 dy 4 dz 30` describes exactly the block range it always did, a size of zero being one block wide rather than none. Areas are tested against the player's bounding box, five times a second, first match wins; clipping a corner counts, the way the selector counted it. Entry plays the sound and the title, then hands out the tag through `applyRegionTag` — the same function a border gate calls — so a gate crossing and an area entry can never leave a player wearing two region tags. A player banned from the region is not admitted; there is no gate to hold shut, so they simply keep the region they had. `/metro_area list` and `/metro_area remove <n>` manage the set, which is saved with the world.
- **The region tag is restated on join.** It is the mod's tag now, so the mod puts it back after a `/tag` sweep, a data wipe, or anything else that took it off.
- **`hsr` and `bfr` ship as known regions.** The two international buffers that belong to no one — high speed rail and the airport — get translated names and take part in tag clean-up, so `INHSR` and `INBFR` behave like every other region tag rather than like leftovers.
- **Sharing from the cloud window.** The share list was reachable only through `/cloud share`, `/cloud unshare` and `/cloud shares`. There is now a button beside the panel that opens a sharing view over the window: who you share with, a remove button each, a name box to add one, and the list of people who share with you, each one a button that opens their storage. It is drawn over the same screen rather than as a screen of its own, so opening it never closes the container. An add or a remove shows immediately and the server's answer replaces the list, so a share reads as instant instead of waiting out a round trip.

### Fixed

- **Cloud storage could not be opened in creative.** The button was added by a mixin on the survival inventory screen, and the `0` shortcut asked whether the open screen was that same class. Creative uses a different screen entirely, so in creative there was no button and the key did nothing. Both now hang off Fabric's screen events and accept either inventory. The key also steps aside for any focused text box, which is what stops it being swallowed by creative's search bar — that bar reads the digit through character input, which a key handler cannot cancel.
- **The mouse cursor jumped to the middle of the screen after every button press.** Each action ended by reopening the menu. Reopening makes the server close the old container first, the client answers a closed screen by grabbing the mouse, and the next screen releases it again — and releasing the mouse warps the cursor to the centre of the display. No action reopens anything now: the menu's storage slots read through a view the server can repoint, so changing tab, sorting, renaming or deleting updates the window that is already open.
- **Items lagged going in and out of storage.** Same cause. Every reopen tore the menu down and reset the synchronisation state id, and a click already in flight across that boundary was rolled back by the full resynchronisation that follows. With the reopens gone the state id survives the whole session.
- **The window did not fit a short screen, and its buttons could not be reached.** The panel was centred on its own 222 pixels while the tab strip sat 17 pixels above it and two control rows sat 41 pixels below, so the whole thing needed 304 pixels of interface height and quietly ran off the bottom below that — which is every 1080p screen at interface scale 4, and 768p at scale 3. The layout now reserves the strip and the rows before placing the panel, and where even that will not fit, the controls are pinned to the bottom edge and overlap the panel rather than leaving the screen.
- **A platform corner face was culled while it was still visible.** `platform_outer_corner` marked the east face of its lower step as cullable, but that step ends four pixels short of the block boundary, so the face was dropped against any solid neighbour that could not actually hide it.

### Changed

- **The licence notice names the modification and keeps every original credit.** It now reads the upstream copyright of Arrokoth233 and Radekemia, then a line saying the work was modified by AimedOrpheus177 for Wah On Ar. The notice is added to the original rather than put in its place, which is what MIT asks for; the mod's own author list — Arrokoth233, Radekemia, HQIDK, ShirahaneExpress, Yomi_307, AimedOrpheus — is unchanged.

- **Block faces cull against their neighbours.** Not one model in the mod carried a `cullface` marker outside the platform pieces, so nothing the mod places could ever have a face dropped: a wall of station blocks drew every buried inner face. 409 faces across 45 models are now marked, each one verified to sit flush on the boundary it names. On top of that the platform, ceiling and awning blocks drop the faces an identical neighbour covers — they are all `noOcclusion`, which stops the game culling anything against them on its own. The coverage test is the same one the game runs for solid blocks, so a face is only dropped when nothing of it could have been seen, and the answer is worked out once per block state.
- **Two client mixins became none.** The inventory button and the `0` key no longer patch the inventory screen; the only mixin left on that side reads where a container window was placed. Less to collide with another mod that touches the same screens.
- **The self check went from 73 assertions to 90.** The seventeen new ones hold the area geometry: a zero size is one block wide, corners normalise whichever way round they are given, a negative size runs back from the origin, a box never matches outside its own dimension, an area survives a save, an area naming no region is dropped rather than tagging everyone, and the two buffer regions still produce `INHSR` and `INBFR`.
- **`gradlew selfCheck` runs the self check.** It shipped with instructions for a hand built class path; there is a task for it now.

Before this build goes live, take the tagging chain out of the world. Nothing breaks if both run — the mod removes every other region tag whenever it grants one — but the chain would keep writing its own `INAREA` markers for no reason, and two things setting the same tags is the situation this release exists to end.

`Metropolis_20.2.0.jar` · 773,078 B · `sha256 293f7f4f22b39d6cad87e9ad2629bee200430cf3be6082a74b4a675b0bafa64b`

## 20.1.1

### Fixed

- **Eleven missing-model warnings on every resource reload.** The awning pillar, beam, roof and emergency pillar, and the fluorescent lamp, all extend one base class named for a horizontal axis — which nevertheless declared the three-value x/y/z property. That left each of them with an `axis=y` state no model covered. The base now declares the genuine two-value horizontal property. It is still named `axis`, so no blockstate file changed, and `axis=y` was never reachable in play: placement reads a horizontal direction, rotation never yields Y, and the pillars copy the axis only from other pillars.
- **The mining tags came back.** 19.0.19 shipped `mineable/pickaxe` and `needs_stone_tool` block tags; 20.0.0 and 20.1.0 lost them, because the source tree they were rebuilt from does not carry that generated output and the generator no longer produces it. Without the tags every station block broke by hand, at hand speed, ignoring tool tiers. Both files are restored exactly as 19.0.19 had them — the same 44 and 31 blocks, all still registered — so mining behaves the way it did before.

### Changed

- The self-check went from 68 assertions to 73. The five new ones hold that axis property to exactly `x` and `z`, still under the name `axis`.

Known and deliberately untouched: `needs_stone_tool` has been filed under `mineable/` since 19.0.19, and the game reads that tag from a path without that folder — so it has never taken effect. Restoring it as-is keeps mining identical to what the server has run for months; correcting the path would newly require a stone pickaxe on 31 blocks, which is a separate decision.

`Metropolis_20.1.1.jar` · 750,477 B · `sha256 5ea60fe6ee658a75ff802b0d40f5caa04b75b9863a9435efffa481314d943d28`

## 20.1.0

### Added

- **Cloud storage.** A per-player store kept outside the world save: six rows of 54 slots, up to nine tabs. `/clear`, death and inventory wipes never reach it. It can be shared with up to 64 other players, sorts on demand or automatically, and can be downloaded as a file from the web panel. Full item NBT survives, so enchantments, custom names and block entity data all come back. Two ways in: the button at the bottom left of the inventory screen, or `0` while the inventory is open.
- **A format of its own for cloud items.** Saves no longer reuse the vanilla container layout; they use a versioned compact structure — `s` slot, `id`, `n` count, `tag`. An item id that no longer exists is dropped and logged, never quietly substituted. Saves written in the old layout still load.
- **Permission ranks.** Five levels — visitor, citizen, manager, admin, owner — each with a command blacklist or whitelist. The gate sits in the game's command dispatch, so other mods' commands are covered too. The console and command blocks are never gated, and `/metro_rank` and `/metro_perm` always stay open to level-4 operators, so nobody can lock themselves out.
- **Region tool.** An operator-only item: right-click a gate machine to stamp a region onto it, sneak-right-click to open a picker where a region id can be typed or searched.
- **Border tags.** Crossing a border gate adds that region's tag — `INWTC`, `INWOA` and so on — and removes the tags of every other region. A player banned from the region is turned away at the gate instead.
- **Translation overrides with live reload.** Administrators can add translation keys and have them apply immediately, synced to clients. This covers text the mod itself renders, not vanilla or other mods.

### Fixed

- **The web panel ignored a changed port.** Editing the bind address or port in the config left the panel listening on the old socket, which from outside looked exactly like a refused connection. A changed binding now reopens the socket, `/metro_web restart` exists, and the status command reports what is actually bound.

### Security

- The web panel speaks plain HTTP. Bound to `0.0.0.0` and reachable from the internet it sends the username and PIN in clear text — put it behind an SSH tunnel or a TLS reverse proxy. From this version on, any non-loopback bind logs a warning.

`Metropolis_20.1.0.jar` · 748,244 B · `sha256 beaf3d328b779af04584c9e6c4877e9238f38173ed8528245aa21211f61e5b0f`

## 20.0.0

The first build maintained here, adding the region system on top of 19.0.19.

### Added

- **Region data.** Regions, residency, ID card numbers, warnings, bans and notes live in their own save file inside the world.
- **Immigration screen.** An in-game view of a player's record, ID card and ban status. Ban notices are sent as raw data, so the client renders times in its own time zone.
- **Web panel.** Served by an HTTP server inside the mod. Accounts authenticate with a PBKDF2-HMAC-SHA256 hashed PIN and hold a random session token. The login command is console-only, so a PIN never appears in chat.
- **Ban duration parsing.** `7d`, `12h30m`, `90s`, `perm` and the like, shared by the in-game commands and the web panel.

Two discrepancies in this build, both corrected later: the `fabric.mod.json` inside the jar read 19.1.0 rather than the 20.0.0 it was published as, aligned from 20.1.0 on; and the mining tags went missing here, restored in 20.1.1.

`Metropolis_20.0.0.jar` · 663,096 B · `sha256 3b1b87d975cb97ebd7e4f5f3ffde6c57854788673e09130703f7f118427cfff8`

## 19.0.19

The build the server started on: upstream's Wah On Ar release with no local changes. It supplies the station itself.

- Ticket vendors, charging machines and fare adjustment machines, with their multi-page screens.
- Turnstiles, including IC-card-only and ID-only variants, security doors and security inspection machines.
- Platforms, platform screen doors and semi-automatic small doors, bumpers, ceilings, fluorescent lamps, tunnel lights.
- Awning pillars, beams and roofs, cables and their corners, cordons, sittable benches, cameras, ITV monitors, station signs.
- The `mineable/pickaxe` and `needs_stone_tool` block tags, which the two versions after it went without until 20.1.1 put them back.

`Metropolis_19.0.19.jar` · 583,448 B · `sha256 30b8930f8ef6dc42fd9f9c5a233d3f54f1e53367950bf5a0a0dee22c3a40a726`

## A note on version numbers

The manager decides whether an update exists by comparing the version string in map.json and nothing else — the checksum only verifies that a download arrived intact. Swapping the file under an unchanged version is therefore invisible to anyone who already installed it, so every content change has to take a new number. That is why 20.1.0 followed 20.0.0 so closely.
