package team.dovecotmc.metropolis.util;

import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Reflection bridge to EMTR 3.3.1's mtr.api.EmtrApi for server-side live arrival countdowns
 * and platform/gate names. Safely returns null on vanilla MTR 3.2.2 without ClassNotFoundException.
 */
public final class EmtrArrivalBridge {
    public record ArrivalInfo(String platformName, long etaSeconds) {}

    private static volatile boolean initialized = false;
    private static @Nullable Method emtrApiServerMethod = null;
    private static @Nullable Method railwayViewPlatformMethod = null;
    private static @Nullable Method railwayViewArrivalsMethod = null;
    private static @Nullable Method platformNameMethod = null;
    private static @Nullable Method arrivalMillisMethod = null;
    private static @Nullable Method arrivalRouteIdMethod = null;
    private static @Nullable Method arrivalTerminatingMethod = null;

    private EmtrArrivalBridge() {
    }

    private static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            Class<?> emtrApiClass = Class.forName("mtr.api.EmtrApi");
            emtrApiServerMethod = emtrApiClass.getMethod("server", ServerLevel.class);
            Class<?> railwayViewClass = Class.forName("mtr.api.RailwayView");
            railwayViewPlatformMethod = railwayViewClass.getMethod("platform", long.class);
            railwayViewArrivalsMethod = railwayViewClass.getMethod("arrivals", long.class);
            Class<?> platformViewClass = Class.forName("mtr.api.Views$Platform");
            platformNameMethod = platformViewClass.getMethod("name");
            Class<?> arrivalViewClass = Class.forName("mtr.api.Views$Arrival");
            arrivalMillisMethod = arrivalViewClass.getMethod("arrivalMillis");
            arrivalRouteIdMethod = arrivalViewClass.getMethod("routeId");
            try {
                arrivalTerminatingMethod = arrivalViewClass.getMethod("terminating");
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
            emtrApiServerMethod = null;
        }
    }

    public static boolean isAvailable() {
        init();
        return emtrApiServerMethod != null;
    }

    @Nullable
    public static ArrivalInfo queryNextArrival(@Nullable ServerLevel level, long platformId, long filterRouteId) {
        init();
        if (emtrApiServerMethod == null || level == null || platformId == 0L) {
            return null;
        }
        try {
            Object view = emtrApiServerMethod.invoke(null, level);
            if (view == null) {
                return null;
            }
            String platName = "";
            if (railwayViewPlatformMethod != null && platformNameMethod != null) {
                Object platObj = railwayViewPlatformMethod.invoke(view, platformId);
                if (platObj != null) {
                    Object nameObj = platformNameMethod.invoke(platObj);
                    if (nameObj instanceof String s) {
                        platName = s;
                    }
                }
            }
            long now = System.currentTimeMillis();
            long bestEta = -1L;
            if (railwayViewArrivalsMethod != null && arrivalMillisMethod != null) {
                Object listObj = railwayViewArrivalsMethod.invoke(view, platformId);
                if (listObj instanceof List<?> list) {
                    for (Object arr : list) {
                        if (arr == null) continue;
                        if (filterRouteId != 0L && arrivalRouteIdMethod != null) {
                            Object rId = arrivalRouteIdMethod.invoke(arr);
                            if (rId instanceof Number n && n.longValue() != filterRouteId) {
                                continue;
                            }
                        }
                        if (arrivalTerminatingMethod != null) {
                            Object term = arrivalTerminatingMethod.invoke(arr);
                            if (term instanceof Boolean b && b) {
                                continue;
                            }
                        }
                        Object msObj = arrivalMillisMethod.invoke(arr);
                        if (msObj instanceof Number n) {
                            long diffSec = Math.max(0L, (n.longValue() - now) / 1000L);
                            if (bestEta < 0L || diffSec < bestEta) {
                                bestEta = diffSec;
                            }
                        }
                    }
                }
            }
            if (platName.isEmpty() && bestEta < 0L) {
                return null;
            }
            return new ArrivalInfo(platName, bestEta);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
