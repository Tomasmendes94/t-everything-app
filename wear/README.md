# T on the watch

What it does and why: `PLAN.md`, section 12.

## First install

The watch and the PC have to be on the same Wi-Fi.

1. On the watch: Settings > System > About > Versions, tap "Build number" seven times.
2. Settings > Developer options: turn on "ADB debugging" and "Wireless debugging".
3. In "Wireless debugging", tap "Pair new device". It shows an address and a code.
4. On the PC, with `T-watch.apk` of the same release that is on the phone:

```
adb pair <address with the port of the pairing screen>
adb connect <address with the port of the Wireless debugging screen>
adb install T-watch.apk
adb shell appops set io.github.tomasmendes94.everything REQUEST_INSTALL_PACKAGES allow
```

The last line lets T on the watch install its own updates. Then open T once on the watch, and turn "Wireless debugging" off again,
because it uses battery.

5. Add the tile: hold a tile or swipe to the end of the tiles, then add "Calories", "Saved meals" and "Budget".

## Test

`scripts/watch-test.sh` says what it needs.
