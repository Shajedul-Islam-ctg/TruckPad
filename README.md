# TruckPad v1.2

## 1. PC (once)
```bash
unzip TruckPad-Receiver.zip && cd receiver && sh install.sh
```
Then start "TruckPad Receiver" from the app menu and leave its window open.

## 2. Phone
Install [TruckPad-v1.2.apk](https://github.com/Shajedul-Islam-ctg/TruckPad/releases/latest/download/TruckPad-v1.2.apk) (allow "install unknown apps").

Connect the phone to the same Wi-Fi as the PC, or plug in USB and turn on USB tethering.
The top of the app turns green: CONNECTED. If it does not, open SETTINGS > PC address
and type an address that the receiver window prints.

## 3. ETS2 (once)
Start the receiver before the game. In Options > Controls choose keyboard plus "TruckPad Wheel",
then assign the steering, throttle, brake and clutch axes, and set the transmission to sequential.
To assign a pedal, turn on SETTINGS > Freeze steering first, so tilting the phone is not picked up.
In the same screen assign RANGE, SPLIT and AUX LIGHT (click the action, press the phone button).
If the controls do not respond, turn Steam Input off for the game.

## Editing the layout
SETTINGS > Edit layout. Drag a control to move it. Tap it, then drag the orange dot to resize.
DONE saves. RESET LAYOUT restores the original.

## Touch wheel and dots
The touch wheel turns in a circle; set how far in SETTINGS. Dots show what the app thinks is on.
The game cannot report back, so if a dot is wrong use SETTINGS > Fix indicator dots by hand.

## Driving notes
- Hold the phone at your normal angle and press RE-CENTRE.
- Hold ENGINE to start the engine.
- Buttons other than RANGE, SPLIT and AUX LIGHT press ETS2's default keys. If you changed a key
  in the game, change BUTTONS in truckpad_receiver.py to match. The game window must be focused.
- LIGHTS and WIPERS count key presses. If they get out of step with the game, switch both off in
  the game, then press SETTINGS > "Game lights and wipers are OFF now".
- Use it on your home network: the receiver does not ask for a password.

## Downloads
- [TruckPad-v1.2.apk](https://github.com/Shajedul-Islam-ctg/TruckPad/releases/latest/download/TruckPad-v1.2.apk)
- [TruckPad-Receiver.zip](https://github.com/Shajedul-Islam-ctg/TruckPad/releases/download/Truckpad-Receiver.zip/TruckPad-Receiver.zip)
