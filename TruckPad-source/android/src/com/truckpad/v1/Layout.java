package com.truckpad.v1;

import java.util.*;

/** Where every control sits, on a 1600 x 720 design grid that is stretched to the phone. */
public class Layout {
    public static final int HOLD = 0, PEDAL = 1, PAD = 2, WHEEL = 3, LIGHTS = 4, WIPERS = 5, CAMERA = 6, MENU = 7, CENTER = 8;

    /** Order matters: it must match BUTTONS in truckpad_receiver.py. */
    public static final String[] BITS = {
        "left", "right", "hazard", "lights", "highbeam", "beacon", "aux", "wiper",
        "engine", "park", "gearup", "geardown", "range", "splitter", "horn", "airhorn",
        "flash", "ccset", "ccres", "ccup", "ccdown", "diff", "trailer", "retup",
        "retdown", "engbrake", "cam1", "cam2", "cam3", "cam4", "cam5", "cam6", "cam7", "cam8"
    };

    public static int bit(String name) {
        for (int i = 0; i < BITS.length; i++) if (BITS[i].equals(name)) return i;
        return -1;
    }

    public static class Control {
        public final int type;
        public final String id, label;
        public float x, y, w, h;
        Control(int type, String id, String label, float x, float y, float w, float h) {
            this.type = type; this.id = id; this.label = label;
            this.x = x; this.y = y; this.w = w; this.h = h;
        }
        public boolean hit(float px, float py) { return px >= x && px < x + w && py >= y && py < y + h; }

        /** SETTINGS and RE-CENTRE stay put, so there is always a way back. */
        public boolean editable() { return type != MENU && type != CENTER; }
        public float minW() { return type == LIGHTS || type == WIPERS ? 248 : type == WHEEL || type == PAD ? 160 : 80; }
        public float minH() { return type == PEDAL ? 160 : type == LIGHTS || type == WIPERS ? 72 : type == WHEEL ? 120 : 56; }

        /** Moves or resizes, snapped to an 8 unit grid and kept on screen below the top bar. */
        public void place(float nx, float ny, float nw, float nh) {
            w = clamp(snap(nw), minW(), 1600);
            h = clamp(snap(nh), minH(), 720 - TOP);
            x = clamp(snap(nx), 0, 1600 - w);
            y = clamp(snap(ny), TOP, 720 - h);
        }

        public String save() { return x + "," + y + "," + w + "," + h; }

        public void load(String saved) {
            if (saved == null) return;
            try {
                String[] p = saved.split(",");
                place(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3]));
            } catch (RuntimeException ignored) { }
        }
    }

    public static final float TOP = 84;

    private static float snap(float v) { return Math.round(v / 8f) * 8f; }
    private static float clamp(float v, float low, float high) { return Math.max(low, Math.min(high, v)); }

    public static List<Control> build() {
        List<Control> c = new ArrayList<Control>();
        c.add(new Control(MENU, "menu", "SETTINGS", 1270, 12, 170, 66));
        c.add(new Control(CENTER, "center", "RE-CENTRE", 1080, 12, 178, 66));

        c.add(new Control(LIGHTS, "lightmode", "LIGHTS", 0, 88, 488, 96));
        c.add(new Control(WIPERS, "wipers", "WIPERS", 0, 184, 488, 104));
        c.add(new Control(HOLD, "left", "\u25C0 LEFT", 0, 296, 144, 80));
        c.add(new Control(HOLD, "hazard", "HAZARD", 152, 296, 184, 80));
        c.add(new Control(HOLD, "right", "RIGHT \u25B6", 344, 296, 144, 80));
        c.add(new Control(WHEEL, "wheel", "STEERING", 0, 384, 488, 336));
        c.add(new Control(HOLD, "aux", "AUX LIGHT", 504, 88, 280, 72));
        c.add(new Control(CAMERA, "camera", "CAMERA VIEW", 504, 168, 280, 72));
        c.add(new Control(HOLD, "diff", "DIFF LOCK", 504, 248, 136, 112));
        c.add(new Control(HOLD, "splitter", "SPLIT", 648, 248, 136, 112));
        c.add(new Control(HOLD, "engbrake", "ENGINE BRAKE", 504, 368, 136, 112));
        c.add(new Control(HOLD, "beacon", "BEACON", 648, 368, 136, 112));
        c.add(new Control(HOLD, "trailer", "TRAILER", 504, 488, 136, 112));
        c.add(new Control(HOLD, "range", "RANGE", 648, 488, 136, 112));
        c.add(new Control(HOLD, "horn", "HORN", 504, 608, 136, 112));
        c.add(new Control(HOLD, "airhorn", "AIR HORN", 648, 608, 136, 112));
        c.add(new Control(PAD, "pad", "LOOK AROUND", 800, 88, 280, 272));
        c.add(new Control(HOLD, "flash", "FLASH", 800, 368, 136, 112));
        c.add(new Control(HOLD, "ccset", "CRUISE SET", 944, 368, 136, 112));
        c.add(new Control(HOLD, "ccdown", "CRUISE -", 800, 488, 136, 112));
        c.add(new Control(HOLD, "ccup", "CRUISE +", 944, 488, 136, 112));
        c.add(new Control(HOLD, "retdown", "RETARD -", 800, 608, 136, 112));
        c.add(new Control(HOLD, "retup", "RETARD +", 944, 608, 136, 112));
        c.add(new Control(PEDAL, "clutch", "CLUTCH", 1096, 88, 168, 272));
        c.add(new Control(HOLD, "ccres", "RESUME", 1096, 368, 168, 112));
        c.add(new Control(HOLD, "park", "PARK BRAKE", 1096, 488, 168, 112));
        c.add(new Control(HOLD, "engine", "ENGINE", 1096, 608, 168, 112));
        c.add(new Control(HOLD, "geardown", "GEAR -", 1272, 88, 152, 120));
        c.add(new Control(HOLD, "gearup", "GEAR +", 1432, 88, 152, 120));
        c.add(new Control(PEDAL, "brake", "BRAKE", 1272, 216, 152, 504));
        c.add(new Control(PEDAL, "throttle", "GAS", 1432, 216, 152, 504));
        return c;
    }
}
