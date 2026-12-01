# Ride Assist (inDrive + Jeeny)

Android app that watches the screens of ride apps and, if you switch it on, accepts offers that match your
rules (price, pickup distance, rating, pickup/destination words, schedule, your location). It reads the screen
through an Android AccessibilityService. It does not touch the apps' network traffic or files, uses no root,
and nothing leaves the phone.

> **Read this first**
> - inDrive's and Jeeny's terms very likely forbid automated accepting. Your driver account can be flagged or banned.
> - Do not use it while driving. Set rules up while parked.
> - **inDrive** is built from real dumps of app version **5.186.0** (English UI, Lahore) and its parser passes
>   tests against them. It has not been run on a phone yet: always do a dry-run session first (see below).
> - **Jeeny is still unverified** (no real dumps yet). The app only logs `WOULD_ACCEPT` for it and never taps.
> - The Android module was not compiled in the environment that created it (no Android SDK, build downloads
>   blocked). The `core` module (parser, rules, adapters) compiled and its 44 unit tests pass.

## How inDrive works in this app

inDrive is a **two-step** flow, and the app follows it:

1. **Feed** (list of requests): there is no Accept button here. The app evaluates each visible card; if one
   passes, it taps the card to **open** it (logged as `OPENED`).
2. **Details screen** (bottom sheet): the app reads the offer again (it now also sees the full pickup and
   destination), checks the rules again, and only then taps **"Accept for RsXXX"**. After one accepted ride the
   master switch turns itself off.

It never taps the counter-bid buttons or "Close". If the amount on the Accept button differs from the fare shown
on the screen, the offer is skipped (`parse_warning`). A random 300-900 ms pause precedes each tap and the screen
is re-read first; if the offer changed, nothing is tapped.

**What inDrive does not show:** the trip length. The card has one "~2,8 km", read here as the **distance to the
pickup** (inferred from the dump: a Township pickup and a Thokar Niaz Baig destination are far more than the
1.2 km shown; confirm on your phone, and if it is actually the trip length set `DISTANCE_IS_PICKUP = false` in
`IndriveAdapter.kt`). So **"min fare per km" and trip-distance rules cannot work for inDrive**; if you set them,
every offer is skipped as `unreadable`. Use min fare, max pickup km, rating, and the pickup/destination words.

## Layout

| Path | What it is |
|---|---|
| `core/` | Plain Kotlin/JVM: parser, `RuleEngine`, geo, adapters, registry, uiautomator XML reader. Builds and tests anywhere. |
| `app/` | Android app: accessibility service, settings screen, log screen + CSV export, quick-settings tile. |
| `fixtures/indrive/` | Real inDrive 5.186.0 dumps (passenger names and house numbers replaced). Used by the tests. |
| `fixtures/jeeny/` | Put real Jeeny dumps here. |

## Build

1. Open the folder in Android Studio (it creates `local.properties` and the Gradle wrapper, and includes `:app`).
2. Run on a phone, or `./gradlew :app:assembleDebug`.
3. Core tests alone: `gradle :core:test`.

## First run (do this in order)

1. Open the app, tap **1** and enable *Ride Assist* under Accessibility. Tap **2** (location) and **3** (battery).
2. Choose **inDrive**, tick **Watch this app**, enter your rules, **Save**. Leave **Live tapping** OFF.
3. Turn on the master switch (or the quick-settings tile), open inDrive on the request feed, and watch
   **Offer log** for a while. Every offer shows what was read and which rule accepted or rejected it. Compare
   a few rows with what is on screen. Only if the numbers are right, tick **Live tapping**.

## Rules (per app)

Minimum fare, maximum pickup km, minimum rating, **pickup-address words** (allow / block), **destination words**
(allow / block), whole-card words, an allowed driver area (circle: latitude, longitude, radius), active days and a
time window (overnight windows work), max accepts per session, cooldown. Fare-per-km and trip-distance rules exist
but need an app that shows the trip length (inDrive doesn't).

Pickup-address words are the practical way to say "only my area" on inDrive, because the card shows
neighbourhood names (e.g. allow `Johar Town, Township`). The driver-area circle checks where *you* are, not
where the pickup is.

**Safety property:** if a rule is set but the value could not be read from the screen (no rating, a card
scrolled half out of view so its destination is missing), the offer is *skipped*, never accepted. The
driver-area rule also skips when location is unknown or older than 10 minutes.

Known limits: only one circle and one time window in the UI (the engine supports several); no map picker;
amounts are read from "Rs..." text, so a non-English app language may not parse.

## Making an adapter live (Jeeny, or inDrive after an update)

1. Park, open the ride app on its offer list **and** on an opened offer, and capture dumps:
   ```
   adb shell uiautomator dump /sdcard/offer.xml
   adb pull /sdcard/offer.xml fixtures/<app>/name.xml
   ```
   Replace passenger names and exact house numbers before sharing or committing them.
2. See what the adapter reads, on your laptop:
   `gradle :core:run --args="indrive fixtures/indrive/feed_v5_186_0.xml"`
   It prints stage, fare, pickup km, rating, and the addresses per offer.
3. If a dump has almost no text, the app is hiding that screen from accessibility. Stop there; do not work around it.
4. Write the adapter from the real view ids (see `IndriveAdapter.kt` for the pattern), add a test that loads
   your dump (see `IndriveAdapterTest`), run `gradle :core:test`, then set that adapter's `VERIFIED = true`.

## After an inDrive update

If the log shows offers no longer being read, re-capture the two dumps, run step 2, and update the `ID_*`
constants at the bottom of `IndriveAdapter.kt`. The tests will tell you what broke.
