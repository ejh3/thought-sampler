# Thought Sampler

A small Android app for randomized experience sampling (ESM). It buzzes at random moments, asks what you were
thinking just before, and compares three weeks of answers with published studies.

```mermaid
flowchart LR
    A[Start study] --> B[Draw 1 random time per hour<br>14 a day, 21 days]
    B --> C[Buzz]
    C -->|opened within 10 min| D[Survey]
    C -->|not opened| M[missed]
    C -->|phone off or notifications off| N[not_delivered]
    D -->|saved| E[answered]
    D -->|thought is gone| F[no_recall]
    E & F & M & N --> G[(On-device database)]
    G -->|any time| H[CSV]
    G -->|after day 21| I[Results against the studies]
```

The app has no internet permission, so data leaves the phone only when you export it.

## Design

| Setting | Value | Why |
| --- | --- | --- |
| Schedule | One uniformly random time in each of 14 one-hour blocks, 21 days (294 prompts) | Study plan |
| Minimum gap | 15 minutes | One prompt always closes before the next |
| Alert | Acts as an alarm: 30-second buzz, then up to 30 seconds of alarm sound if you don't react (optional), wakes a locked phone | Works in vibrate mode, silent mode and most Do Not Disturb modes |
| Time to open | 10 minutes, then logged as missed | Same limit as Baumeister Study 2 |
| Time to save | 14 minutes after the buzz | Stops half-finished surveys lingering |
| Time zone change | Remaining prompts are redrawn for local hours | Travel |
| When you can't answer | Silence it, then answer within the 10 minutes or let it count as missed | The studies had 57% (Beaty) and 75% (Baumeister) of prompts answered |
| Results | Hidden until the study ends | Avoids changing your behavior |

| Question | Follows |
| --- | --- |
| 1. Recalling a specific experience? If yes, for how long? | Gardner et al. 2012 |
| 2. Past, present, future (5 minute boundaries, pick any) or no temporal aspect | Baumeister et al. 2020, Study 1 |
| 3. Dominant orientation | Beaty et al. 2018, Baumeister Study 2 |
| 4. Alone or with others | Simplified from Baumeister et al. |

### Benchmarks

| Measure | Benchmark | Source |
| --- | --- | --- |
| Recalling a personal memory | 15.5% | Gardner (15.35% women, 15.74% men, SD about 10 points) |
| Any past / only past | 9.0% / 3.8% | Baumeister S1, share of all thoughts |
| Any future | 29.6% | Baumeister S1 |
| No temporal aspect | 24.4% | Baumeister S1 |
| Mainly past / present / future | 13% / 68% / 19% | Beaty |
| Mainly past / present / future | 6.2% / 68.0% / 25.8% | Baumeister S2 |

### Things to know when comparing

- **Gardner's definition is narrow.** A memory must be a brief, specific episode you lived through. Repeated events
  and hours-long stretches don't count unless you recall one particular moment.
- **Gardner divided by all calls made**, and did not report how many went unanswered. The app shows your rate both
  per answer and per prompt.
- **Beaty and Baumeister S2 had no atemporal option**, so question 3 folds it into "present". Use question 2 for atemporal thought.
- **Answer about the moment before the first buzz**, however long it takes you to pick up. `seconds_to_open` lets you check whether slow answers differ.
- Prompts are one per hour here. The studies used 6 to 17 a day on their own schedules.

## When a prompt can still be silent

Total-silence Do Not Disturb blocks everything. Silent mode combined with a mode that blocks alarms wakes the screen
but does not buzz. Both show up in the CSV as `do_not_disturb` = 1.

## CSV columns

`status` is `answered`, `no_recall`, `missed` or `not_delivered`. Only `answered` rows are valid samples. Times are ISO 8601
with the local offset. `past`, `present`, `future` and `no_temporal_aspect` are 0 or 1. `do_not_disturb` is 1 if the phone
was in any Do Not Disturb mode when the prompt arrived. Practice prompts are never exported.

## Build

Needs JDK 21 and Android SDK 36.

```
./gradlew testDebugUnitTest assembleRelease
```

Release signing reads `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), which is not in
version control. Updates must use the same key, or Android will make you uninstall and lose your data.

## Sources

- Gardner et al. (2012), [Quantitative Measurements of Autobiographical Memory Content](https://journals.plos.org/plosone/article?id=10.1371/journal.pone.0044809). Practice examples adapted from Supporting Information S1, CC BY.
- Beaty, Seli and Schacter (2018), [Thinking about the past and future in daily life](https://link.springer.com/10.1007/s00426-018-1075-7).
- Baumeister et al. (2020), [Everyday Thoughts in Time](https://carlsonschool.umn.edu/sites/carlsonschool.umn.edu/files/2026-01/vohs-et-al-2020-pspb-mental-time-travel.pdf).
