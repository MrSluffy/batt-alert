# BattAlert

![BattAlert banner](docs/banner.jpg)

**Charge one phone while you use another, and know when to unplug it.**

If you have more than one Android phone, BattAlert tells the phone in your hand when another one starts charging or is full (or reaches the level you choose, like 80%). You don't need to keep checking the charging phone.

- **No internet needed.** Your phones talk to each other directly over your home Wi-Fi, or through one phone's hotspot.
- **No account, no cloud.** Battery information stays between your own phones.
- **Works in the background.** Alerts arrive while the app is closed and your screen is off.

BattAlert only *tells* you when to unplug. It can't stop a phone from charging.

---

## What you need

- Two or more Android phones running **Android 10 or newer**
- All of them on the **same Wi-Fi network**, or connected to one phone's hotspot. The Wi-Fi doesn't need working internet.

## Install

Install BattAlert on **every** phone you want to use, from the Releases page of this project. Then open it once on each phone.

## Set up each phone

When you first open BattAlert, a **Finish setup** card lists anything it still needs:

1. **Allow notifications**, so this phone can show charging alerts.
2. **Allow local network access** (Android 17 and newer), so your phones can find each other.
3. **Keep "Background connection" on.** This lets alerts arrive while BattAlert is closed. It shows a small, silent notification ("Watching your phones") that you can hide in your phone's notification settings.
4. **Recommended:** go to **Settings → Battery optimization** and set BattAlert to **Unrestricted**. Some phones (many Samsung, Xiaomi, OnePlus and Huawei models) otherwise stop background apps, and alerts arrive late.

## Pair your phones

1. Connect all phones to the same Wi-Fi, or to one phone's hotspot.
2. On the first phone, tap **Add phone → Show code**.
3. On the second phone, tap **Add phone → Scan code** and point the camera at the code.
4. For each additional phone, scan the code on any phone that's already paired. All phones learn about each other automatically.

A code works for 5 minutes. Tap **New code** if it runs out.

## Choose where alerts go

Alerts go to the phone you're holding, the **on-hand** phone. You can see which one it is on the **Alerts go to** card at the top of the screen.

- **Switch to the phone in your hand:** tap **Use this phone**.
- **Pick a different phone:** tap **Change**.

You can change this from any of your phones, and the others follow.

## What you'll be told

- **Charging Started:** a phone was plugged in, with its battery level.
- **Battery Fully Charged!** or **Battery at 80%** (or your chosen level): time to unplug.
- **Charger disconnected:** a phone was unplugged. This one is off unless you turn it on.

Each alert appears once per charge. You won't get repeated alerts while a phone sits at 100%.

## Settings you can change

- **Default charge threshold:** 80%, 85%, 90%, 95% or 100% (the default).
- **Per phone:** tap a phone on the main screen to change its threshold and turn each type of alert, sound and vibration on or off.
- **Fallback alerts:** if the on-hand phone can't be reached, your other phones are alerted after a short wait (you choose 1–10 minutes). This is on by default.
- **Theme:** light, dark, or follow your phone. Also wallpaper colors (Android 12+).

## If something isn't working

| What you see | What to try |
|---|---|
| A phone says **Not reachable** | Pull down on the main screen to recheck, or open that phone and tap **Check connection**. Make sure both phones are on the same Wi-Fi and BattAlert's background connection is on there. |
| Pairing says it **couldn't reach the other phone** | Check that both phones are on the same Wi-Fi and the code hasn't expired. Guest or public Wi-Fi often blocks phones from seeing each other; use your home Wi-Fi or a hotspot instead. |
| Alerts arrive late or not at all | Set BattAlert's battery usage to **Unrestricted** and keep **Background connection** on, on every phone. |
| No sound or vibration | Check the phone's sound and vibration switches in BattAlert, and the "Alerts" notification settings for BattAlert on your phone. |
| **Permission needed** | Open **Settings → Permissions** in BattAlert and tap **Allow**. |
| "Alerts waiting to be delivered" | The on-hand phone couldn't be reached yet. Alerts are delivered as soon as the phones can see each other again. |

## Good to know

- **Same network only.** Phones on different networks (for example, one on mobile data away from home) can't reach each other. Alerts wait and are delivered when they're back together. Alerts that are too old by then are kept in the history but don't pop up, so you're never told to unplug a phone that's long since unplugged.
- **Delivery isn't always instant.** A locked phone that has been idle for a while can take a few seconds longer to show an alert.
- **"Force stop" pauses BattAlert** until you open it again. That's how Android works for every app.
- **Reinstalling BattAlert** makes that phone look like a new phone. Remove the old entry on your other phones and pair it again.
- **Your data:** BattAlert doesn't have an account, doesn't use the internet, and only shares battery status with phones you paired. **Settings → Leave group and forget all phones** removes every pairing.

## About

BattAlert is made by **John Andrew Camu** ([GitHub](https://github.com/MrSluffy) · [website](https://mrsluffy.is-pinoy.dev)) and is open source under the [Apache License 2.0](LICENSE).

Want to build it yourself or help out? See [CONTRIBUTING.md](CONTRIBUTING.md).
