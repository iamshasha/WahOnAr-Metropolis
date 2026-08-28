package team.dovecotmc.metropolis.region;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Everything the region system persists: per-player immigration state, region bans, the record
 * book (warnings, bans, notes) and who manages which region.
 *
 * <p>Saved with the overworld so it survives restarts and is reachable from any dimension.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroRegionData extends SavedData {
    public static final String NAME = "metropolis_regions";
    /** 72 hours of online time. */
    public static final long PROMPT_AFTER_SECONDS = 72L * 60L * 60L;

    /** Rank every player starts on, until someone moves them. */
    public static final String DEFAULT_RANK = "citizen";

    private final List<Area> areas = new ArrayList<>();
    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Map<UUID, Set<String>> managers = new HashMap<>();
    private final Map<UUID, String> ranks = new HashMap<>();
    private final Map<String, MetroRank> rankDefs = new LinkedHashMap<>();
    private String defaultRank = DEFAULT_RANK;

    public MetroRegionData() {
        seedRanks();
    }

    public static MetroRegionData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MetroRegionData::load, MetroRegionData::new, NAME);
    }

    /** The ranks a brand new server starts with. Saved data replaces them wholesale. */
    private void seedRanks() {
        rankDefs.put("visitor", new MetroRank("visitor", MetroRank.LEVEL_VISITOR));
        rankDefs.put("citizen", new MetroRank("citizen", MetroRank.LEVEL_CITIZEN));
        rankDefs.put("manager", new MetroRank("manager", MetroRank.LEVEL_MANAGER));
        rankDefs.put("admin", new MetroRank("admin", MetroRank.LEVEL_ADMIN));
        rankDefs.put("owner", new MetroRank("owner", MetroRank.LEVEL_OWNER));
    }

    public static MetroRegionData load(CompoundTag tag) {
        MetroRegionData data = new MetroRegionData();

        CompoundTag playersTag = tag.getCompound("players");
        for (String key : playersTag.getAllKeys()) {
            UUID uuid = parseUuid(key);
            if (uuid != null) {
                data.entries.put(uuid, Entry.load(playersTag.getCompound(key)));
            }
        }

        CompoundTag managersTag = tag.getCompound("managers");
        for (String key : managersTag.getAllKeys()) {
            UUID uuid = parseUuid(key);
            if (uuid == null) {
                continue;
            }
            Set<String> regions = new LinkedHashSet<>();
            ListTag list = managersTag.getList(key, Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                regions.add(list.getString(i));
            }
            data.managers.put(uuid, regions);
        }

        CompoundTag ranksTag = tag.getCompound("ranks");
        for (String key : ranksTag.getAllKeys()) {
            UUID uuid = parseUuid(key);
            if (uuid != null) {
                data.ranks.put(uuid, ranksTag.getString(key));
            }
        }

        CompoundTag defsTag = tag.getCompound("rank_defs");
        if (!defsTag.isEmpty()) {
            // A saved rank table is authoritative, so an admin can delete a rank the mod ships with.
            data.rankDefs.clear();
            for (String key : defsTag.getAllKeys()) {
                data.rankDefs.put(key, MetroRank.load(key, defsTag.getCompound(key)));
            }
        }

        ListTag areasTag = tag.getList("areas", Tag.TAG_COMPOUND);
        for (int i = 0; i < areasTag.size(); i++) {
            Area area = Area.load(areasTag.getCompound(i));
            if (area != null) {
                data.areas.add(area);
            }
        }

        String savedDefault = tag.getString("default_rank");
        if (!savedDefault.isEmpty()) {
            data.defaultRank = savedDefault;
        }

        return data;
    }

    private static UUID parseUuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag playersTag = new CompoundTag();
        entries.forEach((uuid, entry) -> playersTag.put(uuid.toString(), entry.save()));
        tag.put("players", playersTag);

        CompoundTag managersTag = new CompoundTag();
        managers.forEach((uuid, regions) -> {
            ListTag list = new ListTag();
            regions.forEach(region -> list.add(StringTag.valueOf(region)));
            managersTag.put(uuid.toString(), list);
        });
        tag.put("managers", managersTag);

        CompoundTag ranksTag = new CompoundTag();
        ranks.forEach((uuid, rankId) -> ranksTag.putString(uuid.toString(), rankId));
        tag.put("ranks", ranksTag);

        CompoundTag defsTag = new CompoundTag();
        rankDefs.forEach((id, rank) -> defsTag.put(id, rank.save()));
        tag.put("rank_defs", defsTag);

        ListTag areasTag = new ListTag();
        areas.forEach(area -> areasTag.add(area.save()));
        tag.put("areas", areasTag);

        tag.putString("default_rank", defaultRank);

        return tag;
    }

    // region Areas

    /** Every registered area, in the order they are tested. Read only. */
    public List<Area> areas() {
        return Collections.unmodifiableList(areas);
    }

    public void addArea(Area area) {
        areas.add(area);
        setDirty();
    }

    /** @return the area that was removed, or null when the index names none. */
    public Area removeArea(int index) {
        if (index < 0 || index >= areas.size()) {
            return null;
        }
        Area removed = areas.remove(index);
        setDirty();
        return removed;
    }

    /**
     * The first area covering this box in this dimension, or null.
     *
     * <p>First match wins, so overlapping areas are resolved by the order they were added. That is
     * the same rule the command block chain had, where the first chain to run set the tag.
     */
    public Area areaAt(String dimension, net.minecraft.world.phys.AABB box) {
        for (Area area : areas) {
            if (area.covers(dimension, box)) {
                return area;
            }
        }
        return null;
    }

    // endregion

    // region Player state

    public Entry get(UUID uuid) {
        return entries.computeIfAbsent(uuid, u -> new Entry());
    }

    public Map<UUID, Entry> allEntries() {
        return Collections.unmodifiableMap(entries);
    }

    /** Keeps the last seen name so offline players are still readable in the manager views. */
    public void rememberName(UUID uuid, String name) {
        Entry entry = get(uuid);
        if (!name.equals(entry.name)) {
            entry.name = name;
            setDirty();
        }
    }

    /** Every region mentioned so far plus the built-in ones, for command suggestions. */
    public Collection<String> knownRegions() {
        Set<String> names = new TreeSet<>(MetroRegions.BUILTIN_REGIONS);
        entries.values().forEach(entry -> {
            if (!entry.region.isEmpty()) names.add(entry.region);
            if (!entry.startRegion.isEmpty()) names.add(entry.startRegion);
            names.addAll(entry.bans.keySet());
        });
        managers.values().forEach(names::addAll);
        areas.forEach(area -> names.add(area.region));
        return names;
    }

    public void setRegion(UUID uuid, String region) {
        Entry entry = get(uuid);
        if (!entry.region.equals(region)) {
            entry.region = region;
            entry.seconds = 0L;
            entry.prompted = false;
        }
        setDirty();
    }

    public void setStartRegion(UUID uuid, String region) {
        Entry entry = get(uuid);
        entry.startRegion = region;
        if (entry.region.isEmpty()) {
            entry.region = region;
        }
        entry.seconds = 0L;
        entry.prompted = false;
        setDirty();
    }

    /**
     * Issues a fresh ID generation. Every card printed before this moment stops matching, which is
     * what makes a stolen or copied card useless.
     *
     * @return the new generation number.
     */
    public int reissueId(UUID uuid, String actor) {
        Entry entry = get(uuid);
        entry.idGeneration++;
        entry.records.add(new Record(Record.Type.ID_REISSUE, entry.startRegion, "", actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
        return entry.idGeneration;
    }

    // endregion

    // region Bans and records

    public void ban(UUID uuid, Ban ban) {
        Entry entry = get(uuid);
        entry.bans.put(ban.region, ban);
        entry.records.add(new Record(Record.Type.BAN, ban.region, ban.reason, ban.bannedBy, ban.start, ban.expiry));
        trimRecords(entry);
        setDirty();
    }

    /** @return true if a ban was actually removed. */
    public boolean unban(UUID uuid, String region, String actor) {
        Entry entry = get(uuid);
        if (entry.bans.remove(region) == null) {
            return false;
        }
        entry.records.add(new Record(Record.Type.UNBAN, region, "", actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
        return true;
    }

    public void warn(UUID uuid, String region, String reason, String actor) {
        Entry entry = get(uuid);
        entry.records.add(new Record(Record.Type.WARNING, region, reason, actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
    }

    public void note(UUID uuid, String region, String text, String actor) {
        Entry entry = get(uuid);
        entry.records.add(new Record(Record.Type.NOTE, region, text, actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
    }

    /** Writes the record book line for a kick. Disconnecting the player is the caller's job. */
    public void recordKick(UUID uuid, String region, String reason, String actor) {
        Entry entry = get(uuid);
        entry.records.add(new Record(Record.Type.KICK, region, reason, actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
    }

    /** @return the ban keeping this player out of the region, or null. Expired bans are dropped. */
    public Ban activeBan(UUID uuid, String region) {
        Entry entry = get(uuid);
        Ban ban = entry.bans.get(region);
        if (ban == null) {
            return null;
        }
        if (ban.hasExpired(System.currentTimeMillis())) {
            entry.bans.remove(region);
            setDirty();
            return null;
        }
        return ban;
    }

    /** All bans still in force for this player, expired ones dropped. */
    public List<Ban> activeBans(UUID uuid) {
        Entry entry = get(uuid);
        long now = System.currentTimeMillis();
        if (entry.bans.values().removeIf(ban -> ban.hasExpired(now))) {
            setDirty();
        }
        return new ArrayList<>(entry.bans.values());
    }

    private void trimRecords(Entry entry) {
        while (entry.records.size() > Entry.MAX_RECORDS) {
            entry.records.remove(0);
        }
    }

    // endregion

    // region Managers

    public Set<String> managedRegions(UUID uuid) {
        return Collections.unmodifiableSet(managers.getOrDefault(uuid, Collections.emptySet()));
    }

    public boolean manages(UUID uuid, String region) {
        return managers.getOrDefault(uuid, Collections.emptySet()).contains(region);
    }

    public boolean addManager(UUID uuid, String region) {
        boolean added = managers.computeIfAbsent(uuid, u -> new LinkedHashSet<>()).add(region);
        if (added) {
            setDirty();
        }
        return added;
    }

    public boolean removeManager(UUID uuid, String region) {
        Set<String> regions = managers.get(uuid);
        if (regions == null || !regions.remove(region)) {
            return false;
        }
        if (regions.isEmpty()) {
            managers.remove(uuid);
        }
        setDirty();
        return true;
    }

    public Map<UUID, Set<String>> allManagers() {
        return Collections.unmodifiableMap(managers);
    }

    // endregion

    // region Ranks

    public String defaultRank() {
        return defaultRank;
    }

    /** @return true when the id names a rank that exists. */
    public boolean setDefaultRank(String rankId) {
        if (!rankDefs.containsKey(rankId)) {
            return false;
        }
        defaultRank = rankId;
        setDirty();
        return true;
    }

    /** The rank id this player sits on, falling back to the default when theirs was deleted. */
    public String rankId(UUID uuid) {
        String id = ranks.get(uuid);
        return id != null && rankDefs.containsKey(id) ? id : defaultRank;
    }

    /** Never null: an unknown id resolves to the default rank, and a missing default to a fresh one. */
    public MetroRank rank(UUID uuid) {
        MetroRank rank = rankDefs.get(rankId(uuid));
        return rank != null ? rank : rankDefs.computeIfAbsent(defaultRank,
                id -> new MetroRank(id, MetroRank.LEVEL_CITIZEN));
    }

    public int rankLevel(UUID uuid) {
        return rank(uuid).level;
    }

    /** @return true when the id names a rank that exists. */
    public boolean setRank(UUID uuid, String rankId, String actor) {
        if (!rankDefs.containsKey(rankId)) {
            return false;
        }
        ranks.put(uuid, rankId);
        Entry entry = get(uuid);
        entry.records.add(new Record(Record.Type.RANK, "", rankId, actor, System.currentTimeMillis()));
        trimRecords(entry);
        setDirty();
        return true;
    }

    public MetroRank rankDef(String rankId) {
        return rankDefs.get(rankId);
    }

    public Map<String, MetroRank> allRanks() {
        return Collections.unmodifiableMap(rankDefs);
    }

    /** @return the new rank, or null when the id is already taken. */
    public MetroRank createRank(String rankId, int level) {
        if (rankDefs.containsKey(rankId)) {
            return null;
        }
        MetroRank rank = new MetroRank(rankId, level);
        rankDefs.put(rankId, rank);
        setDirty();
        return rank;
    }

    /** @return true when the rank existed and was removed. The default rank cannot be deleted. */
    public boolean deleteRank(String rankId) {
        if (rankId.equals(defaultRank) || rankDefs.remove(rankId) == null) {
            return false;
        }
        // Anyone left pointing at it falls back to the default rank rather than losing all permission.
        ranks.values().removeIf(rankId::equals);
        setDirty();
        return true;
    }

    // endregion

    /**
     * A box that grants a region tag to anyone standing in it.
     *
     * <p>This replaces the command block chain that used to do the same job: an area selector fired
     * a short lived {@code <CODE>INAREA} tag, a chain read it, played a sound and a title, added
     * {@code IN<CODE>} and then swept the temporary tags away. The mod now owns the whole sequence,
     * so the tag a player wears always matches the region the mod thinks they are in.
     *
     * <p>Corners are inclusive block coordinates. The test itself is against the player's bounding
     * box, matching the {@code dx/dy/dz} selector the chain used, so clipping a corner counts.
     */
    public static class Area {
        public final String region;
        public final String dimension;
        public final int minX;
        public final int minY;
        public final int minZ;
        public final int maxX;
        public final int maxY;
        public final int maxZ;

        public Area(String region, String dimension, int x1, int y1, int z1, int x2, int y2, int z2) {
            this.region = region;
            this.dimension = dimension;
            this.minX = Math.min(x1, x2);
            this.minY = Math.min(y1, y2);
            this.minZ = Math.min(z1, z2);
            this.maxX = Math.max(x1, x2);
            this.maxY = Math.max(y1, y2);
            this.maxZ = Math.max(z1, z2);
        }

        /**
         * Builds an area from an origin and a size, the form the command block selector used.
         *
         * <p>{@code dx=0} is one block wide, not zero, exactly as {@code @a[x=..,dx=0]} behaves.
         */
        public static Area ofVolume(String region, String dimension, int x, int y, int z, int dx, int dy, int dz) {
            return new Area(region, dimension, x, y, z, x + dx, y + dy, z + dz);
        }

        /** The selector volume: inclusive corners, so the far side runs to max + 1. */
        public net.minecraft.world.phys.AABB box() {
            return new net.minecraft.world.phys.AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0);
        }

        public boolean covers(String otherDimension, net.minecraft.world.phys.AABB other) {
            return dimension.equals(otherDimension) && box().intersects(other);
        }

        /** @return null when the saved area names no region, which would tag nobody. */
        public static Area load(CompoundTag tag) {
            String region = tag.getString("region");
            if (region.isEmpty()) {
                return null;
            }
            return new Area(region, tag.getString("dimension"),
                    tag.getInt("x1"), tag.getInt("y1"), tag.getInt("z1"),
                    tag.getInt("x2"), tag.getInt("y2"), tag.getInt("z2"));
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("region", region);
            tag.putString("dimension", dimension);
            tag.putInt("x1", minX);
            tag.putInt("y1", minY);
            tag.putInt("z1", minZ);
            tag.putInt("x2", maxX);
            tag.putInt("y2", maxY);
            tag.putInt("z2", maxZ);
            return tag;
        }
    }

    public static class Entry {
        /** Keeps the record book from growing without bound on a long lived server. */
        public static final int MAX_RECORDS = 128;

        public String name = "";
        public String startRegion = "";
        public String region = "";
        public long seconds = 0L;
        public boolean prompted = false;
        public int idGeneration = 1;
        public final Map<String, Ban> bans = new LinkedHashMap<>();
        public final List<Record> records = new ArrayList<>();

        /** True once the player has spent the full stay in a region that is not their start region. */
        public boolean canChangeStartRegion() {
            return !region.isEmpty() && !region.equals(startRegion) && seconds >= PROMPT_AFTER_SECONDS;
        }

        public static Entry load(CompoundTag tag) {
            Entry entry = new Entry();
            entry.name = tag.getString("name");
            entry.startRegion = tag.getString("start_region");
            entry.region = tag.getString("region");
            entry.seconds = tag.getLong("seconds");
            entry.prompted = tag.getBoolean("prompted");
            entry.idGeneration = Math.max(1, tag.getInt("id_generation"));

            ListTag bansTag = tag.getList("bans", Tag.TAG_COMPOUND);
            for (int i = 0; i < bansTag.size(); i++) {
                Ban ban = Ban.load(bansTag.getCompound(i));
                entry.bans.put(ban.region, ban);
            }

            ListTag recordsTag = tag.getList("records", Tag.TAG_COMPOUND);
            for (int i = 0; i < recordsTag.size(); i++) {
                entry.records.add(Record.load(recordsTag.getCompound(i)));
            }

            return entry;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("name", name);
            tag.putString("start_region", startRegion);
            tag.putString("region", region);
            tag.putLong("seconds", seconds);
            tag.putBoolean("prompted", prompted);
            tag.putInt("id_generation", idGeneration);

            ListTag bansTag = new ListTag();
            bans.values().forEach(ban -> bansTag.add(ban.save()));
            tag.put("bans", bansTag);

            ListTag recordsTag = new ListTag();
            records.forEach(record -> recordsTag.add(record.save()));
            tag.put("records", recordsTag);

            return tag;
        }
    }

    /** A region ban. {@code expiry} of 0 means permanent. */
    public static class Ban {
        public final String region;
        public final String reason;
        public final String bannedBy;
        public final long start;
        public final long expiry;

        public Ban(String region, String reason, String bannedBy, long start, long expiry) {
            this.region = region;
            this.reason = reason;
            this.bannedBy = bannedBy;
            this.start = start;
            this.expiry = expiry;
        }

        public boolean isPermanent() {
            return expiry <= 0L;
        }

        public boolean hasExpired(long now) {
            return !isPermanent() && now >= expiry;
        }

        public static Ban load(CompoundTag tag) {
            return new Ban(
                    tag.getString("region"),
                    tag.getString("reason"),
                    tag.getString("banned_by"),
                    tag.getLong("start"),
                    tag.getLong("expiry")
            );
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("region", region);
            tag.putString("reason", reason);
            tag.putString("banned_by", bannedBy);
            tag.putLong("start", start);
            tag.putLong("expiry", expiry);
            return tag;
        }
    }

    /** One line in a player's immigration record book. */
    public static class Record {
        public enum Type {
            WARNING, BAN, UNBAN, NOTE, ID_REISSUE, KICK, RANK;

            public static Type of(String name) {
                for (Type type : values()) {
                    if (type.name().equals(name)) {
                        return type;
                    }
                }
                return NOTE;
            }
        }

        public final Type type;
        public final String region;
        public final String reason;
        public final String actor;
        public final long time;
        /** Only meaningful for {@link Type#BAN}: 0 is permanent. */
        public final long expiry;

        public Record(Type type, String region, String reason, String actor, long time) {
            this(type, region, reason, actor, time, 0L);
        }

        public Record(Type type, String region, String reason, String actor, long time, long expiry) {
            this.type = type;
            this.region = region;
            this.reason = reason;
            this.actor = actor;
            this.time = time;
            this.expiry = expiry;
        }

        public static Record load(CompoundTag tag) {
            return new Record(
                    Type.of(tag.getString("type")),
                    tag.getString("region"),
                    tag.getString("reason"),
                    tag.getString("actor"),
                    tag.getLong("time"),
                    tag.getLong("expiry")
            );
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("type", type.name());
            tag.putString("region", region);
            tag.putString("reason", reason);
            tag.putString("actor", actor);
            tag.putLong("time", time);
            tag.putLong("expiry", expiry);
            return tag;
        }
    }
}
