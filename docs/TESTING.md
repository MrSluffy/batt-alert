# Testing on real phones

Automated tests cover the logic (`./gradlew :app:testDebugUnitTest`) and storage, TLS and message handling (`./gradlew :app:connectedDebugAndroidTest`). They can't reproduce Doze, phone makers' background killers, Wi-Fi power saving or real routers. Use these scenarios with three physical phones for any change to battery monitoring, delivery, pairing or background behavior.

## Simulating charging with adb

You don't need a charger for most scenarios:

```sh
adb shell dumpsys battery set ac 1        # plugged in (0 = unplugged)
adb shell dumpsys battery set status 2    # 2 = charging, 3 = discharging, 5 = full
adb shell dumpsys battery set level 100   # battery percentage
adb shell dumpsys battery reset           # back to the real battery
```

With several devices connected, add `-s <serial>` after `adb`.

## Three-device scenarios

Phone **A** charges, phone **B** is on hand, phone **C** is on standby.

| # | Scenario | Expected |
|---|---|---|
| 1 | All three on Wi-Fi without internet; plug A in | B shows "Charging Started" with A's name and battery level within seconds |
| 2 | Same as 1, over C's hotspot | Same as 1 |
| 3 | A reaches its threshold while B is locked with the screen off | B shows "Battery Fully Charged!" (or "Battery at N%"), once |
| 4 | A stays at 100% for an hour | No further alerts |
| 5 | Unplug A for less than 90 s and plug it back in | No repeated "started" or threshold alert |
| 6 | Unplug and replug A after more than 90 s | A new charge; alerts again |
| 7 | Turn off B's Wi-Fi while A charges, turn it back on after 1 min | B gets the queued alert (if still recent). With fallback on, C alerts after the fallback delay |
| 8 | B away for 3 hours, then back | No stale "unplug now" alert; history and current battery levels sync |
| 9 | Restart the router | Phones find each other again and deliver queued alerts when the network returns |
| 10 | Change the on-hand phone on A and C at the same moment | All three settle on the same on-hand phone |
| 11 | Turn off B's Wi-Fi during a delivery | At most one notification per event |
| 12 | Swipe BattAlert away on A; reboot A | The background connection keeps running, or restarts after boot; alerts continue |
| 13 | Deny local network permission (Android 17) | "Permission needed" state; Settings offers **Allow** |
| 14 | Router with client isolation or multicast blocked | Pairing shows "Could not reach the other phone" |
| 15 | Deny notifications on B | B reports the alert as not shown; with fallback on, C alerts |
| 16 | Release build: pair two phones by scanning a code | Pairing completes (catches R8 keep-rule problems that debug builds hide) |

## What to report

For a failing scenario, include the scenario number, each phone's model and Android version, BattAlert's version (Settings → About), and whether the background connection and Unrestricted battery usage were on. A screenshot of the dashboard's activity list on each phone helps.
