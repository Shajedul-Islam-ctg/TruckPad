package com.truckpad.v1;

import java.net.*;
import java.util.*;

/** UDP link to the PC receiver. Plain Java (no Android classes) so it can be tested on a computer. */
public class Link {
    public static final int PORT = 47800;

    /** Latest control values. The UI writes them, the network thread reads them. */
    public static class State {
        public float steer, throttle, brake, clutch;
        public long buttons;
        public int lookX, lookY;
    }

    public final State state = new State();
    public volatile String manualHost = "";
    private volatile String foundHost = "";
    private volatile long lastReply = 0;
    private volatile boolean running;
    private volatile DatagramSocket socket;
    private final int session = new Random().nextInt(1000000000);
    private Thread sender, listener;

    public synchronized void start() {
        if (running) return;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
        } catch (Exception e) { return; }
        running = true;
        final DatagramSocket s = socket;
        sender = new Thread(new Runnable() { public void run() { sendLoop(s); } });
        listener = new Thread(new Runnable() { public void run() { listenLoop(s); } });
        sender.start();
        listener.start();
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        try { sender.join(300); } catch (InterruptedException ignored) { }
        socket.close();
    }

    public boolean connected() { return System.currentTimeMillis() - lastReply < 1500; }

    public String host() { return manualHost.length() > 0 ? manualHost : foundHost; }

    public String packet(int seq) {
        synchronized (state) {
            return "{\"tp\":1,\"id\":" + session + ",\"n\":" + seq
                    + ",\"s\":" + round(state.steer) + ",\"t\":" + round(state.throttle)
                    + ",\"b\":" + round(state.brake) + ",\"c\":" + round(state.clutch)
                    + ",\"k\":" + state.buttons + ",\"x\":" + state.lookX + ",\"y\":" + state.lookY + "}";
        }
    }

    private static float round(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        return Math.round(v * 10000f) / 10000f;
    }

    private void sendLoop(DatagramSocket s) {
        int seq = 0;
        long lastSearch = 0;
        while (running) {
            long now = System.currentTimeMillis();
            String host = host();
            if (!connected() && now - lastSearch > 1000) {
                lastSearch = now;
                if (manualHost.length() == 0) foundHost = "";
                search(s);
            }
            if (host.length() > 0) send(s, packet(++seq), host);
            try { Thread.sleep(16); } catch (InterruptedException e) { return; }
        }
        String host = host();
        if (host.length() > 0) send(s, "{\"tp\":1,\"id\":" + session + ",\"bye\":1}", host);
    }

    /** Ask every local network (Wi-Fi and USB tethering) whether a receiver is there. */
    private void search(DatagramSocket s) {
        String hello = "{\"tp\":1,\"hello\":1}";
        send(s, hello, "255.255.255.255");
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress a : ni.getInterfaceAddresses()) {
                    if (a.getBroadcast() != null) send(s, hello, a.getBroadcast().getHostAddress());
                }
            }
        } catch (Exception ignored) { }
    }

    private void send(DatagramSocket s, String text, String host) {
        try {
            byte[] d = text.getBytes("UTF-8");
            s.send(new DatagramPacket(d, d.length, InetAddress.getByName(host), PORT));
        } catch (Exception ignored) { }
    }

    private void listenLoop(DatagramSocket s) {
        byte[] buf = new byte[256];
        while (running && !s.isClosed()) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                s.receive(p);
                String text = new String(buf, 0, p.getLength(), "UTF-8");
                if (!text.startsWith("TRUCKPAD")) continue;
                String from = p.getAddress().getHostAddress();
                if (manualHost.length() == 0) {
                    if (foundHost.length() == 0) foundHost = from;
                    if (!from.equals(foundHost)) continue;
                }
                lastReply = System.currentTimeMillis();
            } catch (Exception e) {
                if (s.isClosed()) return;
            }
        }
    }
}
