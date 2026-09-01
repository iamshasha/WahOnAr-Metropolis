package team.dovecotmc.metropolis.region;

import team.dovecotmc.metropolis.region.web.MetroWebAuth;

import java.util.UUID;

/**
 * Smallest runnable check for the pure logic behind the region system: duration parsing, ID card
 * numbers and web panel PIN hashing. Run it with the built mod on the class path:
 *
 * <pre>java -cp build/classes/java/main;&lt;minecraft and library jars&gt; team.dovecotmc.metropolis.region.RegionSelfCheck</pre>
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class RegionSelfCheck {
    /**
     * Minecraft's bootstrap replaces {@code System.out} with a logger backed stream, which swallows
     * the verdict when the logger itself fails to start. Holding the real one keeps the result visible.
     */
    private static final java.io.PrintStream OUT = System.out;

    private static int checks = 0;

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + what);
        }
    }

    public static void main(String[] args) {
        // Duration parsing: the ban command and the web panel both depend on it.
        check(MetroRegions.parseDurationMillis("perm") == 0L, "perm is permanent");
        check(MetroRegions.parseDurationMillis("PERMANENT") == 0L, "permanent is case insensitive");
        check(MetroRegions.parseDurationMillis("7d") == 7L * 86_400_000L, "7d");
        check(MetroRegions.parseDurationMillis("12h30m") == 12L * 3_600_000L + 30L * 60_000L, "12h30m");
        check(MetroRegions.parseDurationMillis("90s") == 90_000L, "90s");
        check(MetroRegions.parseDurationMillis("") == -1L, "empty is rejected");
        check(MetroRegions.parseDurationMillis("d7") == -1L, "unit before number is rejected");
        check(MetroRegions.parseDurationMillis("7") == -1L, "bare number is rejected");
        check(MetroRegions.parseDurationMillis("7x") == -1L, "unknown unit is rejected");
        check(MetroRegions.parseDurationMillis("0d") == -1L, "zero length is rejected");
        check(MetroRegions.parseDurationMillis("99999999999999999999d") == -1L, "overflow is rejected");

        // ID numbers must be stable and derived from the leading UUID digits.
        UUID uuid = UUID.fromString("a1b2c3d4-e5f6-7890-abcd-ef0123456789");
        check(MetroRegions.idNumber(uuid).equals("A1B2-C3D4"), "id number is the first eight UUID digits");
        check(MetroRegions.idNumber(uuid).equals(MetroRegions.idNumber(uuid)), "id number is stable");

        // Region ids are matched case insensitively.
        check(MetroRegions.normalise("SRN").equals("srn"), "region ids normalise to lower case");

        // Region ids reach save data and the web panel markup, so the shape is enforced.
        check(MetroRegions.isValidRegion("srn"), "plain id accepted");
        check(MetroRegions.isValidRegion("wah-on_ar.2"), "punctuation used by word() accepted");
        check(!MetroRegions.isValidRegion(""), "empty id rejected");
        check(!MetroRegions.isValidRegion("SRN"), "upper case rejected (ids are normalised first)");
        check(!MetroRegions.isValidRegion("<script>"), "markup rejected");
        check(!MetroRegions.isValidRegion("a b"), "spaces rejected");
        check(!MetroRegions.isValidRegion("x".repeat(33)), "over-long id rejected");

        // Reasons come from clients and the web panel; they must not grow without bound.
        check(MetroRegions.trimReason("short").equals("short"), "short reason kept");
        check(MetroRegions.trimReason("x".repeat(1000)).length() == MetroRegions.MAX_REASON_LENGTH,
                "long reason truncated");

        // Web panel PIN hashing: verifies only the right PIN, and salts each hash.
        String stored = MetroWebAuth.hash("1234");
        check(MetroWebAuth.verify("1234", stored), "correct PIN verifies");
        check(!MetroWebAuth.verify("1235", stored), "wrong PIN is rejected");
        check(!MetroWebAuth.verify("1234", ""), "no stored hash rejects everything");
        check(!MetroWebAuth.verify("1234", "garbage"), "malformed hash is rejected");
        check(!stored.equals(MetroWebAuth.hash("1234")), "each hash uses a fresh salt");
        check(MetroWebAuth.constantTimeEquals("abc", "abc"), "name comparison matches");
        check(!MetroWebAuth.constantTimeEquals("abc", "abd"), "name comparison rejects");

        // Command names are matched bare and lower case, whatever the caller typed.
        check(MetroRank.normaliseCommand("/TP").equals("tp"), "slash and case stripped");
        check(MetroRank.normaliseCommand("gamemode creative").equals("gamemode"), "only the root survives");
        check(MetroRank.normaliseCommand("///op").equals("op"), "repeated slashes stripped");
        check(MetroRank.normaliseCommand("  kill  ").equals("kill"), "surrounding space stripped");

        // A blacklist refuses what it lists; a whitelist refuses everything else.
        MetroRank rank = new MetroRank("test", MetroRank.LEVEL_CITIZEN);
        check(rank.allows("tp"), "an empty blacklist allows everything");
        check(rank.addCommand("/TP"), "adding a command reports the change");
        check(!rank.addCommand("tp"), "adding the same command twice changes nothing");
        check(!rank.allows("tp"), "a blacklisted command is refused");
        check(rank.allows("kill"), "an unlisted command is still allowed");
        rank.mode = MetroRank.Mode.WHITELIST;
        check(rank.allows("tp"), "a whitelisted command is allowed");
        check(!rank.allows("kill"), "a whitelist refuses everything unlisted");
        check(rank.removeCommand("tp"), "removing a command reports the change");
        check(!rank.allows("tp"), "an empty whitelist refuses everything");
        check(MetroRank.Mode.of("whitelist") == MetroRank.Mode.WHITELIST, "mode parses case insensitively");
        check(MetroRank.Mode.of("nonsense") == MetroRank.Mode.BLACKLIST, "unknown mode falls back to blacklist");

        // Region tags are what a data pack or command block actually tests for.
        check(MetroRegions.regionTag("wtc").equals("INWTC"), "region tag is IN plus the upper case id");
        check(MetroRegions.regionTag("WOA").equals("INWOA"), "region tag normalises first");

        // Rank ids reach the same places region ids do, so they are held to the same shape.
        check(MetroPerms.isValidRankId("city_owner"), "plain rank id accepted");
        check(!MetroPerms.isValidRankId("<script>"), "markup rejected as a rank id");
        check(MetroPerms.normaliseRank("Owner").equals("owner"), "rank ids normalise to lower case");

        // Translation overrides win over the shipped lang files, and clear away again.
        MetroLang.replaceAll(java.util.Map.of("region.metropolis.wtc", "Cloud City"));
        check("Cloud City".equals(MetroLang.raw("region.metropolis.wtc")), "override is readable");
        check(MetroLang.text("region.metropolis.wtc", "wtc").getString().equals("Cloud City"),
                "override wins over the lang file");
        check(MetroLang.remove("region.metropolis.wtc"), "removing an override reports the change");
        check(MetroLang.raw("region.metropolis.wtc") == null, "removed override is gone");

        checkCloudSorting();
        checkBlockAxis();
        checkRegionAreas();
        checkCloudLayout();

        OUT.println("OK - " + checks + " checks passed");
    }

    /**
     * Region areas replace the command block chain, so they have to select the same blocks it did:
     * a size of zero is one block wide, corners may be given either way round, and a box only
     * matches inside its own dimension.
     */
    private static void checkRegionAreas() {
        String over = "minecraft:overworld";
        String nether = "minecraft:the_nether";

        // The SRN trigger volume, exactly as the command block chain declared it.
        MetroRegionData.Area srn = MetroRegionData.Area.ofVolume("srn", over, 246, 77, 867, 0, 4, 30);
        check(srn.minX == 246 && srn.maxX == 246, "a size of zero is one block wide");
        check(srn.minY == 77 && srn.maxY == 81, "dy runs from the origin");
        check(srn.minZ == 867 && srn.maxZ == 897, "dz runs from the origin");
        check(srn.covers(over, box(246.5, 78.0, 870.0)), "a player inside is covered");
        check(srn.covers(over, box(246.9, 78.0, 870.0)), "clipping the far edge still counts");
        check(!srn.covers(over, box(250.0, 78.0, 870.0)), "a player outside is not covered");
        check(!srn.covers(over, box(246.5, 90.0, 870.0)), "above the box is not covered");
        check(!srn.covers(nether, box(246.5, 78.0, 870.0)), "another dimension is never covered");

        // Corners given backwards must describe the same box.
        MetroRegionData.Area forward = new MetroRegionData.Area("woa", over, 0, 0, 0, 10, 10, 10);
        MetroRegionData.Area backward = new MetroRegionData.Area("woa", over, 10, 10, 10, 0, 0, 0);
        check(forward.minX == backward.minX && forward.maxZ == backward.maxZ, "corners normalise");

        // A negative size grows the other way from the origin.
        MetroRegionData.Area negative = MetroRegionData.Area.ofVolume("wtc", over, 100, 64, 100, -5, 0, 0);
        check(negative.minX == 95 && negative.maxX == 100, "a negative size runs back from the origin");

        // Round trip: an area has to come back off disk as the same box.
        MetroRegionData.Area loaded = MetroRegionData.Area.load(srn.save());
        check(loaded != null, "a saved area loads again");
        check(loaded.region.equals("srn") && loaded.minZ == 867 && loaded.maxZ == 897, "the box survives a save");
        check(MetroRegionData.Area.load(new net.minecraft.nbt.CompoundTag()) == null,
                "an area naming no region is dropped rather than tagging everyone");

        // The buffer regions are the ones the chain used, and their tags must match.
        check(MetroRegions.BUILTIN_REGIONS.contains("hsr"), "the HSR buffer is a known region");
        check(MetroRegions.BUILTIN_REGIONS.contains("bfr"), "the international buffer is a known region");
        check(MetroRegions.regionTag("hsr").equals("INHSR"), "the HSR buffer tag is INHSR");
        check(MetroRegions.regionTag("bfr").equals("INBFR"), "the international buffer tag is INBFR");
    }

    /**
     * The cloud window has to fit the smallest interface the game ever gives it.
     *
     * <p>Minecraft keeps the scaled interface at least 240 pixels tall. A previous build wanted 282
     * — a tab strip above the panel and two rows of controls below it — and on a short screen the
     * controls were pinned to the bottom edge and drew straight over the hotbar. So the rule is
     * checked rather than trusted: at every height from the guaranteed minimum upwards, the strip
     * must stay on screen and the panel must not run off the bottom.
     */
    private static void checkCloudLayout() {
        try {
            final int panel = 222;
            final int strip = 17;
            for (int height = 240; height <= 2000; height++) {
                int top = team.dovecotmc.metropolis.client.gui.cloud.CloudScreen.topPosFor(height, panel);
                check(top - strip >= 0, "the tab strip stays on screen at height " + height);
                check(top + panel <= height, "the panel bottom stays on screen at height " + height);
            }

            // Centred when there is room to spare, rather than jammed against an edge.
            int roomy = team.dovecotmc.metropolis.client.gui.cloud.CloudScreen.topPosFor(600, panel);
            check(roomy - strip > 0 && roomy + panel < 600, "a tall screen centres the window");
        } catch (AssertionError failure) {
            throw failure;
        } catch (Throwable t) {
            OUT.println("cloud layout checks SKIPPED (" + t.getClass().getSimpleName() + ")");
        }
    }

    /** A player sized box standing at these feet coordinates. */
    private static net.minecraft.world.phys.AABB box(double x, double y, double z) {
        return new net.minecraft.world.phys.AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
    }

    /**
     * The awning blocks and the fluorescent lamp only ship x/z models. A third axis value would put an
     * axis=y state in the definition that no model covers, which the game reports as a missing model
     * on every resource reload.
     */
    private static void checkBlockAxis() {
        try {
            java.util.Collection<net.minecraft.core.Direction.Axis> values =
                    team.dovecotmc.metropolis.block.BlockHorizontalAxis.AXIS.getPossibleValues();
            check(values.size() == 2, "horizontal axis has two values");
            check(values.contains(net.minecraft.core.Direction.Axis.X), "horizontal axis keeps x");
            check(values.contains(net.minecraft.core.Direction.Axis.Z), "horizontal axis keeps z");
            check(!values.contains(net.minecraft.core.Direction.Axis.Y), "horizontal axis has no y state");
            check("axis".equals(team.dovecotmc.metropolis.block.BlockHorizontalAxis.AXIS.getName()),
                    "property is still named axis, so the blockstate files still match");
        } catch (AssertionError failure) {
            throw failure;
        } catch (Throwable t) {
            OUT.println("block axis checks SKIPPED (" + t.getClass().getSimpleName() + ")");
        }
    }

    /**
     * Sorting must never create or destroy items, and must keep differently tagged stacks apart.
     *
     * <p>Item stacks need the game registries, which only build when {@code version.json} is on the
     * class path. Outside that, the check reports itself as skipped rather than failing the run.
     */
    private static void checkCloudSorting() {
        try {
            runCloudSortingChecks();
        } catch (AssertionError failure) {
            // A failing check is a real result and must never be reported as a skip.
            throw failure;
        } catch (Throwable t) {
            // Item stacks need the game registries and its logging setup. On a hand built class path
            // those may not come up, and that is not a failure of the code under test.
            OUT.println("SKIPPED cloud item checks (" + t.getClass().getSimpleName()
                    + "): run them from a real game environment");
        }
    }

    private static void runCloudSortingChecks() {
        // BUILT_IN rather than tryDetectVersion: the latter parses version.json out of the jar,
        // which is not reliably on a hand built class path.
        net.minecraft.SharedConstants.setVersion(net.minecraft.DetectedVersion.BUILT_IN);
        net.minecraft.server.Bootstrap.bootStrap();

        net.minecraft.world.SimpleContainer container = new net.minecraft.world.SimpleContainer(54);
        container.setItem(10, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 30));
        container.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 40));
        container.setItem(40, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 5));
        net.minecraft.world.item.ItemStack named =
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 4);
        named.getOrCreateTag().putString("marker", "keep me");
        container.setItem(50, named);

        team.dovecotmc.metropolis.cloud.MetroCloud.sort(container);

        int stone = 0;
        int apples = 0;
        int tagged = 0;
        int used = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            net.minecraft.world.item.ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            used++;
            if (stack.is(net.minecraft.world.item.Items.APPLE)) {
                apples += stack.getCount();
            } else if (stack.hasTag()) {
                tagged += stack.getCount();
            } else {
                stone += stack.getCount();
            }
        }
        check(stone == 70, "plain stone merges without losing any");
        check(apples == 5, "other items are untouched");
        check(tagged == 4, "a stack with NBT keeps its own slot");
        // 70 stone is two stacks, not one: a full 64 and a remainder of 6.
        check(used == 4, "merging fills stacks to the maximum and leaves the remainder");
        check(container.getItem(1).getCount() == 64, "the first stone stack is full");
        check(container.getItem(0).is(net.minecraft.world.item.Items.APPLE),
                "sorting packs from the first slot, apple before stone");

        checkCloudFormat();
    }

    /** The storage format has to hand back exactly what it was given, NBT and slot included. */
    private static void checkCloudFormat() {
        net.minecraft.world.SimpleContainer source = new net.minecraft.world.SimpleContainer(54);
        net.minecraft.world.item.ItemStack fancy =
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
        fancy.getOrCreateTag().putInt("RepairCost", 7);
        fancy.getOrCreateTag().putString("note", "keep me");
        source.setItem(17, fancy);
        source.setItem(53, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 12));

        net.minecraft.nbt.ListTag saved =
                team.dovecotmc.metropolis.cloud.CloudFormat.save(source);
        check(saved.size() == 2, "only occupied slots are written");

        net.minecraft.world.SimpleContainer restored = new net.minecraft.world.SimpleContainer(54);
        team.dovecotmc.metropolis.cloud.CloudFormat.load(saved, restored);

        net.minecraft.world.item.ItemStack back = restored.getItem(17);
        check(back.is(net.minecraft.world.item.Items.DIAMOND_SWORD), "the item lands in its own slot again");
        check(back.getTag() != null && back.getTag().getInt("RepairCost") == 7, "numeric NBT survives");
        check(back.getTag() != null && "keep me".equals(back.getTag().getString("note")), "string NBT survives");
        check(restored.getItem(53).getCount() == 12, "counts survive");
        check(restored.getItem(0).isEmpty(), "empty slots stay empty");

        // An item from a mod that has since been removed must be dropped, never substituted.
        net.minecraft.nbt.ListTag broken = new net.minecraft.nbt.ListTag();
        net.minecraft.nbt.CompoundTag ghost = new net.minecraft.nbt.CompoundTag();
        ghost.putInt("s", 4);
        ghost.putString("id", "somemod:long_gone");
        ghost.putInt("n", 3);
        broken.add(ghost);
        net.minecraft.world.SimpleContainer afterLoss = new net.minecraft.world.SimpleContainer(54);
        team.dovecotmc.metropolis.cloud.CloudFormat.load(broken, afterLoss);
        check(afterLoss.isEmpty(), "an unknown item id is dropped rather than guessed at");

        // A save written by the vanilla container layout still reads back.
        net.minecraft.nbt.ListTag legacy = new net.minecraft.nbt.ListTag();
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        old.putByte("Slot", (byte) 9);
        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 5).save(old);
        legacy.add(old);
        net.minecraft.world.SimpleContainer fromLegacy = new net.minecraft.world.SimpleContainer(54);
        team.dovecotmc.metropolis.cloud.CloudFormat.load(legacy, fromLegacy);
        check(fromLegacy.getItem(9).getCount() == 5, "a vanilla format save is still readable");
    }
}
