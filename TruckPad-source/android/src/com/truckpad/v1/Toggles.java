package com.truckpad.v1;

/** The app's memory of which on/off controls are active. The game cannot report this back. */
public class Toggles {
    public static final long ENGINE_HOLD_MS = 500;
    private static final String[] SIMPLE = {"hazard", "park", "beacon", "aux", "diff", "trailer",
            "range", "splitter", "engbrake"};

    /** Engine: 0 = off, 1 = electrics on, 2 = running. Others: 0 = off, 1 = on. */
    public final java.util.Map<String, Integer> states = new java.util.HashMap<String, Integer>();

    public static String[] ids() {
        String[] all = java.util.Arrays.copyOf(SIMPLE, SIMPLE.length + 3);
        all[SIMPLE.length] = "left"; all[SIMPLE.length + 1] = "right"; all[SIMPLE.length + 2] = "engine";
        return all;
    }

    public int get(String id) { Integer v = states.get(id); return v == null ? 0 : v; }

    public void press(String id) {
        if (id.equals("left") || id.equals("right")) {
            int now = 1 - get(id);
            states.put("left", 0);
            states.put("right", 0);
            states.put(id, now);
            return;
        }
        for (String s : SIMPLE) if (s.equals(id)) states.put(id, 1 - get(id));
    }

    /** The engine key depends on how long it was held, so it is decided on release. */
    public void release(String id, long heldMs) {
        if (!id.equals("engine")) return;
        int now = get(id);
        if (heldMs >= ENGINE_HOLD_MS) states.put(id, now == 2 ? 0 : 2);
        else states.put(id, now == 0 ? 1 : 0);
    }

    /** Correct a dot by hand without sending anything to the game. */
    public void cycle(String id) {
        for (String s : ids()) if (s.equals(id)) states.put(id, (get(id) + 1) % (id.equals("engine") ? 3 : 2));
    }

    /** How far a finger moved around the wheel centre, in degrees, clockwise positive. */
    public static float turn(float cx, float cy, float x0, float y0, float x1, float y1) {
        double d = Math.toDegrees(Math.atan2(y1 - cy, x1 - cx) - Math.atan2(y0 - cy, x0 - cx));
        if (d > 180) d -= 360;
        if (d < -180) d += 360;
        return (float) d;
    }
}
