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

        c.add(new Control(HOLD, "left", "\u25C0 LEFT", 16, 90, 150, 100));
        c.add(new Control(HOLD, "right", "RIGHT \u25B6", 1434, 90, 150, 100));
        c.add(new Control(PEDAL, "clutch", "CLUTCH", 16, 204, 150, 500));
        c.add(new Control(PEDAL, "brake", "BRAKE", 1262, 204, 154, 500));
        c.add(new Control(PEDAL, "throttle", "GAS", 1430, 204, 154, 500));

        c.add(new Control(LIGHTS, "lightmode", "LIGHTS", 182, 90, 408, 92));
        c.add(new Control(WIPERS, "wipers", "WIPERS", 182, 194, 408, 92));
        grid(c, 182, 298, 408, 92, new String[][]{{"hazard", "HAZARD"}, {"beacon", "BEACON"}, {"aux", "AUX LIGHT"}});
        grid(c, 182, 402, 408, 92, new String[][]{{"flash", "FLASH"}, {"diff", "DIFF LOCK"}, {"trailer", "TRAILER"}});
        grid(c, 182, 506, 408, 198, new String[][]{{"horn", "HORN"}, {"airhorn", "AIR HORN"}});

        c.add(new Control(WHEEL, "wheel", "STEERING", 606, 90, 366, 200));
        c.add(new Control(PAD, "pad", "LOOK AROUND", 606, 302, 366, 192));
        c.add(new Control(CAMERA, "camera", "CAMERA VIEW", 606, 506, 366, 78));
        grid(c, 606, 596, 366, 108, new String[][]{{"engine", "ENGINE"}, {"park", "PARK BRAKE"}});

        grid(c, 988, 90, 258, 130, new String[][]{{"geardown", "GEAR -"}, {"gearup", "GEAR +"}});
        grid(c, 988, 232, 258, 80, new String[][]{{"range", "RANGE"}, {"splitter", "SPLIT"}});
        grid(c, 988, 324, 258, 80, new String[][]{{"retdown", "RETARD -"}, {"retup", "RETARD +"}});
        c.add(new Control(HOLD, "engbrake", "ENGINE BRAKE", 988, 416, 258, 78));
        grid(c, 988, 506, 258, 93, new String[][]{{"ccset", "CRUISE SET"}, {"ccres", "RESUME"}});
        grid(c, 988, 611, 258, 93, new String[][]{{"ccdown", "CRUISE -"}, {"ccup", "CRUISE +"}});
        return c;
    }

    private static void grid(List<Control> c, float x, float y, float w, float h, String[][] items) {
        float gap = 12, each = (w - gap * (items.length - 1)) / items.length;
        for (int i = 0; i < items.length; i++)
            c.add(new Control(HOLD, items[i][0], items[i][1], x + i * (each + gap), y, each, h));
    }
}
