#!/bin/sh
# One-time setup on Zorin OS / Ubuntu. Run as your normal user: ./install.sh
set -e
cd "$(dirname "$0")"
if [ "$(id -u)" = 0 ]; then echo "Run without sudo; the script asks for the password itself."; exit 1; fi

echo 'KERNEL=="uinput", SUBSYSTEM=="misc", TAG+="uaccess", OPTIONS+="static_node=uinput"' |
  sudo tee /etc/udev/rules.d/60-truckpad.rules >/dev/null
echo uinput | sudo tee /etc/modules-load.d/truckpad.conf >/dev/null
sudo modprobe uinput
sudo udevadm control --reload-rules
sudo udevadm trigger --name-match=uinput

if command -v ufw >/dev/null && sudo ufw status | grep -q "Status: active"; then
  sudo ufw allow 47800/udp
fi

mkdir -p "$HOME/.local/share/truckpad" "$HOME/.local/share/applications"
cp truckpad_receiver.py "$HOME/.local/share/truckpad/"
cat > "$HOME/.local/share/applications/truckpad.desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=TruckPad Receiver
Comment=Phone controller for Euro Truck Simulator 2
Exec=python3 "$HOME/.local/share/truckpad/truckpad_receiver.py"
Terminal=true
Icon=input-gaming
Categories=Game;
DESKTOP
echo "Done. Start 'TruckPad Receiver' from the app menu."
