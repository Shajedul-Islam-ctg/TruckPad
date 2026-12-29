#!/usr/bin/env python3
"""TruckPad receiver: turns UDP packets from the phone into a virtual wheel, keyboard and mouse.

Uses only the Python standard library and the kernel's /dev/uinput.
  python3 truckpad_receiver.py            normal use
  python3 truckpad_receiver.py --dry-run  print events instead of creating devices
"""
import fcntl, json, os, select, signal, socket, struct, subprocess, sys, time

PORT = 47800
TIMEOUT = 0.5  # seconds without packets before every control is released

EV_SYN, EV_KEY, EV_REL, EV_ABS = 0, 1, 2, 3
ABS_X, ABS_Y, ABS_Z, ABS_RX = 0, 1, 2, 3
REL_X, REL_Y, BTN_LEFT = 0, 1, 0x110
BTN_JOY = 0x120

# Linux key codes
K = {"E": 18, "H": 35, "J": 36, "K": 37, "L": 38, "B": 48, "N": 49, "C": 46, "V": 47, "T": 20,
     "P": 25, "O": 24, "F": 33, "[": 26, "]": 27, ";": 39, "'": 40, "SPACE": 57, "LSHIFT": 42,
     "LCTRL": 29, "KPPLUS": 78, "KPMINUS": 74, "KPENTER": 96,
     "1": 2, "2": 3, "3": 4, "4": 5, "5": 6, "6": 7, "7": 8, "8": 9}

# Same order as Layout.BITS in the app. ("key", name) = ETS2 default keyboard key.
# ("joy", n) = joystick button that you bind once in the game.
BUTTONS = [
    ("left", "key", "["), ("right", "key", "]"), ("hazard", "key", "F"), ("lights", "key", "L"),
    ("highbeam", "key", "K"), ("beacon", "key", "O"), ("aux", "joy", 0), ("wiper", "key", "P"),
    ("engine", "key", "E"), ("park", "key", "SPACE"), ("gearup", "key", "LSHIFT"),
    ("geardown", "key", "LCTRL"), ("range", "joy", 1), ("splitter", "joy", 2), ("horn", "key", "H"),
    ("airhorn", "key", "N"), ("flash", "key", "J"), ("ccset", "key", "C"), ("ccres", "key", "KPENTER"),
    ("ccup", "key", "KPPLUS"), ("ccdown", "key", "KPMINUS"), ("diff", "key", "V"),
    ("trailer", "key", "T"), ("retup", "key", ";"), ("retdown", "key", "'"), ("engbrake", "key", "B"),
] + [("cam%d" % i, "key", str(i)) for i in range(1, 9)]


class Device:
    """One virtual input device created through /dev/uinput."""

    def __init__(self, name, product, keys=(), rels=(), axes=()):
        self.fd = os.open("/dev/uinput", os.O_WRONLY | os.O_NONBLOCK)
        for ev, needed in ((EV_KEY, keys), (EV_REL, rels), (EV_ABS, axes)):
            if needed:
                fcntl.ioctl(self.fd, 0x40045564, ev)          # UI_SET_EVBIT
        for code in keys:
            fcntl.ioctl(self.fd, 0x40045565, code)            # UI_SET_KEYBIT
        for code in rels:
            fcntl.ioctl(self.fd, 0x40045566, code)            # UI_SET_RELBIT
        for code, low, high in axes:
            fcntl.ioctl(self.fd, 0x40045567, code)            # UI_SET_ABSBIT
            fcntl.ioctl(self.fd, 0x401C5504,                  # UI_ABS_SETUP
                        struct.pack("H2x6i", code, 0, low, high, 0, 0, 0))
        fcntl.ioctl(self.fd, 0x405C5503,                      # UI_DEV_SETUP
                    struct.pack("4H80sI", 0x06, 0x1209, product, 1, name.encode(), 0))
        fcntl.ioctl(self.fd, 0x5501)                          # UI_DEV_CREATE

    def emit(self, etype, code, value):
        os.write(self.fd, struct.pack("llHHi", 0, 0, etype, code, value))

    def sync(self):
        self.emit(EV_SYN, 0, 0)

    def close(self):
        fcntl.ioctl(self.fd, 0x5502)                          # UI_DEV_DESTROY
        os.close(self.fd)


class Printer:
    def __init__(self, name):
        self.name = name

    def emit(self, etype, code, value):
        print("EVENT", self.name, etype, code, value, flush=True)

    def sync(self):
        pass

    def close(self):
        pass


def clamp(v, low, high):
    v = float(v)
    if v != v:  # NaN
        return 0.0
    return max(low, min(high, v))


class Controls:
    def __init__(self, dry):
        if dry:
            self.wheel, self.keys, self.mouse = Printer("wheel"), Printer("keys"), Printer("mouse")
        else:
            axes = [(a, -32767, 32767) for a in (ABS_X, ABS_Y, ABS_Z, ABS_RX)]
            self.wheel = Device("TruckPad Wheel", 0x0001, keys=range(BTN_JOY, BTN_JOY + 8), axes=axes)
            self.keys = Device("TruckPad Keyboard", 0x0002, keys=sorted(set(K.values())))
            self.mouse = Device("TruckPad Mouse", 0x0003, keys=[BTN_LEFT], rels=[REL_X, REL_Y])
        self.mask = 0
        self.axes = {}
        self.look = None
        self.neutral()

    def axis(self, code, value):
        if self.axes.get(code) != value:
            self.axes[code] = value
            self.wheel.emit(EV_ABS, code, value)

    def buttons(self, mask):
        changed = mask ^ self.mask
        for i, (_, kind, target) in enumerate(BUTTONS):
            if changed >> i & 1:
                value = mask >> i & 1
                if kind == "key":
                    self.keys.emit(EV_KEY, K[target], value)
                    self.keys.sync()
                else:
                    self.wheel.emit(EV_KEY, BTN_JOY + target, value)
        self.mask = mask

    def apply(self, p):
        # Read everything first, so a malformed packet changes nothing.
        steer = int(clamp(p["s"], -1, 1) * 32767)
        pedals = [int(clamp(p[n], 0, 1) * 65534) - 32767 for n in ("t", "b", "c")]
        mask, x, y = int(p["k"]), int(p["x"]), int(p["y"])
        self.axis(ABS_X, steer)
        for code, value in zip((ABS_Y, ABS_Z, ABS_RX), pedals):
            self.axis(code, value)
        self.buttons(mask)
        self.wheel.sync()
        if self.look is not None:
            dx = int(clamp(x - self.look[0], -200, 200))
            dy = int(clamp(y - self.look[1], -200, 200))
            if dx or dy:
                self.mouse.emit(EV_REL, REL_X, dx)
                self.mouse.emit(EV_REL, REL_Y, dy)
                self.mouse.sync()
        self.look = (x, y)

    def neutral(self):
        self.axis(ABS_X, 0)
        for code in (ABS_Y, ABS_Z, ABS_RX):
            self.axis(code, -32767)
        self.buttons(0)
        self.wheel.sync()
        self.look = None

    def close(self):
        self.neutral()
        for d in (self.wheel, self.keys, self.mouse):
            d.close()


def addresses():
    try:
        return subprocess.check_output(["hostname", "-I"], text=True).split()
    except (OSError, subprocess.CalledProcessError):
        return []


def main():
    try:
        controls = Controls("--dry-run" in sys.argv)
    except (PermissionError, FileNotFoundError):
        sys.exit("Cannot open /dev/uinput. Run ./install.sh once, then try again.")
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", PORT))
    signal.signal(signal.SIGTERM, lambda *a: sys.exit(0))
    print("TruckPad receiver ready. Open the app on your phone.")
    print("This PC's address(es):", ", ".join(addresses()) or "unknown", flush=True)

    owner, last_n, last_time, last_reply = None, 0, 0.0, 0.0
    try:
        while True:
            ready = select.select([sock], [], [], 0.1)[0]
            now = time.monotonic()
            if owner and now - last_time > TIMEOUT:
                controls.neutral()
                owner = None
                print("Phone disconnected, controls released.", flush=True)
            if not ready:
                continue
            data, addr = sock.recvfrom(1024)
            try:
                p = json.loads(data)
                if p.get("tp") != 1:
                    continue
                if p.get("hello"):
                    sock.sendto(b"TRUCKPAD", addr)
                    continue
                me = (addr[0], p["id"])
                if owner and me != owner:
                    continue  # one phone at a time
                if p.get("bye"):
                    controls.neutral()
                    owner = None
                    print("Phone closed the app.", flush=True)
                    continue
                if owner and p["n"] <= last_n:
                    continue  # late or duplicated packet
                controls.apply(p)
                if not owner:
                    print("Phone connected:", addr[0], flush=True)
                owner, last_n, last_time = me, p["n"], now
                if now - last_reply > 0.3:
                    sock.sendto(b"TRUCKPAD", addr)
                    last_reply = now
            except (ValueError, KeyError, TypeError, AttributeError, OverflowError):
                continue
    except KeyboardInterrupt:
        pass
    finally:
        controls.close()


if __name__ == "__main__":
    main()
