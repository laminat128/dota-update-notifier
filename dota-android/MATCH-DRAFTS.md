# Independent offline battlefield

The app generates every line-up, item sequence, battle and outcome locally without importing or replaying match-level records. The on-device model stores aggregated pick frequency and equipment statistics, hero profiles, and timing quantiles only. It displays no rank, external match number, or external result.

Calibration data: public OpenDota summary sample (263 matches) for duration and picks, public detail data for equipment and first-blood timings, and four parsed match summaries for early and late tower timings. Item effects are scaled approximations, builds are randomized and are not historical inventory. Full replay movement or hidden matches were not analyzed. The prior versions' draft sample and TI rosters are not included in this build. Valve supplies the 128 hero images and profile attributes.

Only the first Ancient to reach zero health determines victory; if both receive lethal damage in a single fixed-step update, the earlier modeled crossing ends the game. Kill counts never select the winner. Forts receive damage only through a lane where both defending towers have fallen.
