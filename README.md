# Thought Sampler

How often do you actually think about the past, the future, or nothing in time at all? This Android app finds out by
**experience sampling (ESM)**: it buzzes at random moments, asks what you were thinking just before, and after three
weeks compares your answers with published studies.

| A prompt | The survey | The results |
| --- | --- | --- |
| <img src="docs/screens/cover.png" width="240" alt="Dark screen asking: What were you just thinking? with Answer and Silence buttons"> | <img src="docs/screens/survey.png" width="240" alt="Four short questions answered by tapping, and an optional line of text"> | <img src="docs/screens/results.png" width="240" alt="Your result and its likely range on a 0 to 100% line, with each study average marked and named"> |

*Screens show made-up data.*

- **Private.** The app has no internet permission. Data stays on your phone until you export it.
- **Hard to miss.** Prompts act like alarms, and get through vibrate mode and most Do Not Disturb modes.
- **Unbiased.** Prompt times and results stay hidden until the study ends.
- **Quiet when you sleep.** Prompts stay inside hours you choose, and one tap on "Going to sleep" silences the rest.
- **Yours to analyze.** Everything exports as one CSV file.
- **Six languages.** English, Spanish, French, German, Brazilian Portuguese and Simplified Chinese.

## Use it

You need Android 10 or later. Download the APK from the
[latest release](https://github.com/ejh3/thought-sampler/releases/latest), open it on your phone, and allow the install
when Android asks. Then, in the app:

1. Allow everything in step 1, so prompts can reach you. On Samsung phones, also add the app to **Settings > Battery >
   Background usage limits > Never auto sleeping apps**.
2. Read "How to answer". It takes about two minutes and has five practice examples.
3. Send yourself a practice prompt with the phone locked. Practice is never counted.
4. Set your active hours, the same every day or different by weekday. Prompts never come outside them.
5. Pick a first day in your normal routine and start. The recommended plan is 21 days with one prompt an hour.

When a prompt arrives, answer about the moment before the first buzz. If you're busy, tap Silence and answer within 10
minutes, or let it count as missed. Never answer while driving.

**Going to sleep early, or sleeping in?** Tap "Going to sleep" in the app, "Sleep" on the prompt, or the Sleep button in
Quick Settings (add it by editing your Quick Settings). Everything stays quiet until your next active hours, or for an hour
or two if you choose. Prompts in that time are logged as `asleep`, not missed. Use it only for sleep: silencing busy or
boring moments would skew your results. Do Not Disturb and bedtime modes don't stop prompts, because the app comes through them.

**Back up now and then.** Uninstalling the app or losing the phone loses the data. Use Tools > "Back up raw data", and
avoid opening the file before the study ends.

## How it works

```mermaid
flowchart LR
    A[Start study] --> B[Draw 1 random time per hour<br>within your active hours, 21 days]
    B --> C[Buzz]
    C -->|opened within 10 min| D[Survey]
    C -->|not opened| M[missed]
    B -->|you marked it as sleep| S[asleep]
    C -->|phone off or notifications off| N[not_delivered]
    D -->|saved| E[answered]
    D -->|thought is gone| F[no_recall]
    E & F & M & N & S --> G[(On-device database)]
    G -->|any time| H[CSV]
    G -->|after the last day| I[Results against the studies]
```

## Design

| Setting | Value | Why |
| --- | --- | --- |
| Schedule | One uniformly random time in each hour of your active hours. The default is 8 AM to 10 PM for 21 days, which makes 294 prompts | Study plan |
| Adjustable | Active hours by weekday, 7 to 60 days, one prompt per 30, 60, 90 or 120 minutes | People in Gardner's study also chose their own hours (11 on average, from 5 to 18) and number of calls |
| Changing hours mid-study | Applies from the next day, and redraws only later days | Today's times stay random |
| Sleep button | Sends nothing until your next active hours, or for 1 or 2 hours. Left out of the response rate | Sleep was outside calling hours in the studies |
| Minimum gap | 15 minutes | One prompt always closes before the next |
| Alert | Acts as an alarm: 30-second buzz, then up to 30 seconds of alarm sound if you don't react (optional), wakes a locked phone | Works in vibrate mode, silent mode and most Do Not Disturb modes |
| Time to open | 10 minutes, then logged as missed | Same limit as Baumeister Study 2 |
| Time to save | 14 minutes after the buzz, with a countdown. If time runs out after the four questions are answered, the survey saves itself | Stops half-finished surveys lingering |
| Time zone change | Remaining prompts are redrawn for local hours | Travel |
| When you can't answer | Silence it, then answer within the 10 minutes or let it count as missed | The studies had 57% (Beaty) and 75% (Baumeister) of prompts answered |
| Results | Hidden until the study ends | Avoids changing your behavior |

| Question | Follows |
| --- | --- |
| 1. Were you remembering a specific moment from your own past? If yes, for how long? | Gardner et al. 2012. Their definition is "an episode of your personal past; a memory of something that you have personally experienced in your lifetime" |
| 2. What time was your thought about? Past, present, future (5 minute boundaries) or no time aspect, pick any | Baumeister et al. 2020, Study 1, including the four options and picking several |
| 3. Which was it mainly about? Pick one | Beaty et al. 2018 and Baumeister Study 2. Beaty counted a thought as present if people "were not immediately concerned with an aspect of their past or future" |
| 4. Alone or with others | Simplified from Baumeister et al. |
| 5. What was the thought? (optional text) | Not from the studies. It comes last and is never used in a result, so it can't affect the comparisons |

**What is ours.** The papers don't print their survey screens in full, so the exact sentences are this app's, built around the
quoted definitions. The hint that a memory usually counts as past, the explanation of how the questions fit together, and the
worked examples are also ours, except the lost dog, which is from Gardner's instructions to participants.

None of the papers says where a thought starts or ends. Gardner asked about "that very moment" and Baumeister about the most
recent thought. The guide's aid for this, finishing the sentence "I was thinking about ___" for the instant before the buzz and
picking several times only if the sentence needs them, is ours. It could make combined answers a little rarer than in Baumeister.

### Benchmarks

| Measure | Benchmark | Source |
| --- | --- | --- |
| Recalling a personal memory | 15.5% | Gardner (15.35% women, 15.74% men, SD about 10 points) |
| Any past / only past | 9.0% / 3.8% | Baumeister S1, share of all thoughts |
| Any future | 29.6% | Baumeister S1 |
| No time aspect | 24.4% | Baumeister S1 |
| Mainly past / present / future | 13% / 68% / 19% | Beaty |
| Mainly past / present / future | 6.2% / 68.0% / 25.8% | Baumeister S2 |

### Things to know when comparing

- **Gardner's definition is narrow.** A memory must be a brief, specific episode you lived through. Repeated events
  and hours-long stretches don't count unless you recall one particular moment.
- **Gardner divided by all calls made**, and did not report how many went unanswered. The app shows your rate both
  per answer and per prompt.
- **Beaty and Baumeister S2 had no "no time aspect" option**, so question 3 folds it into "present". Use question 2 for thoughts with no time aspect.
- **Answer about the moment before the first buzz**, however long it takes you to pick up. `seconds_to_open` lets you check whether slow answers differ.
- Prompts are one per hour by default. The studies used 6 to 17 a day on their own schedules.
- **Translations have not been tested.** They were made by an AI and not checked by native speakers. The studies asked their
  questions in English, so small differences in wording could shift answers.

## When a prompt can still be silent

Total-silence Do Not Disturb blocks everything. Silent mode combined with a mode that blocks alarms wakes the screen
but does not buzz. Both show up in the CSV as `do_not_disturb` = 1.

## CSV columns

`status` is `answered`, `no_recall`, `missed`, `not_delivered` or `asleep`. Only `answered` rows are valid samples. Times are ISO 8601
with the local offset. `past`, `present`, `future` and `no_temporal_aspect` are 0 or 1. `do_not_disturb` is 1 if the phone
was in any Do Not Disturb mode when the prompt arrived. `note` is what you
wrote about the thought, if anything. After the study you can also export without notes, for sharing. Practice prompts are never exported.

## Build

Needs JDK 21 and Android SDK 36.

```
./gradlew testDebugUnitTest   # tests, including simulated 21-day studies
./gradlew installDebug        # install on a connected phone
```

The debug build is all you need for your own use. Keep using the same computer to update it, because each computer
signs debug builds with its own key.

For a release build, `./gradlew assembleRelease` reads `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), which is not in
version control. Updates must use the same key, or Android will make you uninstall and lose your data.

## Change it

The code is small and has no dependencies beyond Jetpack Compose. All files are under `app/src/main/java/dev/thoughtsampler` unless the path says otherwise.

| To change | Look in |
| --- | --- |
| Any text, or a translation | `app/src/main/res/values*/strings.xml` |
| Active hours, study length, prompt frequency | `Study` in `core/Model.kt`, and `Setup` in `MainActivity.kt` |
| Response limits, minimum gap, how times are drawn | `core/Rules.kt` |
| Questions | `ui/Survey.kt`, `Answer` in `core/Model.kt`, `Store.kt`, `core/Csv.kt` |
| Benchmarks and results | `core/Stats.kt`, `ui/ResultsView.kt` |
| Instructions and practice examples | `ui/Guide.kt` |
| Buzz, sound, sleep and Do Not Disturb | `Sampler.kt` |

`core/` has no Android code, so it is easy to test. Changing the schedule or questions makes the built-in comparisons less
direct, so update the benchmarks too. If you change what is stored, raise the database version in `Store.kt` and add the
new columns in `onUpgrade`, or people updating mid-study will lose data. If you publish your own version, change
`applicationId` in `app/build.gradle.kts`.

To add a language, copy `res/values/strings.xml` to a new folder such as `res/values-it/` and translate it. The app follows
the phone's language, and Android 13 and later also let you pick one for this app alone.

Issues and pull requests are welcome. The most useful one right now is a native speaker checking a translation.

## Limits

- Tested on an emulated Android 14 phone and one Samsung phone with Android 16. Other makers may delay prompts in their own ways.
- Times are stratified, one per hour of your active hours by default, so prompts are not fully unpredictable.
- One person's data can show a clear difference from a study average, not a population percentile.
- This is a personal research tool, not a medical one.

## Sources

- Gardner et al. (2012), [Quantitative Measurements of Autobiographical Memory Content](https://journals.plos.org/plosone/article?id=10.1371/journal.pone.0044809). Practice examples adapted from Supporting Information S1, CC BY.
- Beaty, Seli and Schacter (2018), [Thinking about the past and future in daily life](https://link.springer.com/10.1007/s00426-018-1075-7).
- Baumeister et al. (2020), [Everyday Thoughts in Time](https://carlsonschool.umn.edu/sites/carlsonschool.umn.edu/files/2026-01/vohs-et-al-2020-pspb-mental-time-travel.pdf).

## License

[MIT](LICENSE). The practice examples adapted from Gardner et al. are CC BY and need their attribution kept.
