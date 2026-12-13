# Offline classifier laboratory and model cards

The [generator and experiment](../scripts/risk_ml.py) use only fabricated independent profiles. Run with Python 3.12.14, NumPy 2.3.5 and scikit-learn 1.8.0. Set OPENBLAS_NUM_THREADS=1 and OMP_NUM_THREADS=1 then run python scripts/risk_ml.py. The [JSON report](risk-ml.json) was identical across two local runs, SHA-256 f527d1b5a2ebd5a878e47fb4bb8fc627fdd56f4dd551e734252c2f385118ca97. These packages are offline experiment dependencies only.

Seed 51403 and four disjoint SeedSequence streams generate one simulated transfer candidate per profile. Training contains 205 positives in 12,000 rows, validation 66 in 4,000, test 71 in 4,000 and shift 112 in 4,000. Ordinary, high-volume, infrequent and unusual legitimate scenarios are negatives. Synthetic abuse, rapid drain and anomaly are positives by scenario definition. Counts, distributions and exact feature generation are in the script and report. A missing-history indicator masks the prior amount and recent funding in about 5% of regular profiles and 25% under shift. Shift also increases legitimate high volume, unusual purchases and positive prevalence.

Feature inputs are integer minor units, synthetic minute and hourly counts, prior declines, recent funding, new account status, prior mean amount, recoveries and history availability. The class identifier and label are excluded. The generator samples overlapping distributions with strong scenario-specific differences. The deterministic reference applies V8 transfer conditions to the generated columns. A review or rejection counts as a flag. These are single-event profiles, not a longitudinal ledger replay. No real data, identity features or API inference.

### Selection and interpretation

Fit on training profiles only. Evaluate thresholds 0.01 to 0.99 by validation F1 independently for each estimator. The binary rules baseline uses 0.5. Test and shift are reporting splits. Repeatedly selecting a model by test results would bias estimates. No model is selected for financial enforcement.

| Model | Cut | TN / FP / FN / TP | Precision | Recall | FPR | FNR | F1 | ROC AUC | Shift F1 |
|---|---:|---|---:|---:|---:|---:|---:|---:|---:|
| Deterministic | .50 | 3176 / 753 / 11 / 60 | .0738 | .8451 | .1917 | .1549 | .1357 | .8267 | .1506 |
| Logistic | .26 | 3911 / 18 / 22 / 49 | .7313 | .6901 | .0046 | .3099 | .7101 | .9879 | .7477 |
| Tree | .19 | 3913 / 16 / 12 / 59 | .7867 | .8310 | .0041 | .1690 | .8082 | .9966 | .8311 |
| Forest | .30 | 3919 / 10 / 14 / 57 | .8507 | .8028 | .0025 | .1972 | .8261 | .9977 | .8319 |
| Boost | .73 | 3927 / 2 / 21 / 50 | .9615 | .7042 | .0005 | .2958 | .8130 | .9966 | .8163 |

Precision asks how many flags match scenario labels. Recall asks how many labeled events are found. FPR divides false alerts by all negatives and FNR divides missed positives by all positives. F1 is their precision-recall harmonic mean. Predicting all negatives achieves 98.225% accuracy here while detecting zero positives. ROC AUC evaluates ranking across thresholds. Inspect precision-recall alongside it because positives are rare. Average precision was .0651, .8297, .8684, .9293 and .9098 respectively. The rules were designed for precautionary review, a different goal from classification.

Calibration compares estimated positive frequency with observed label frequency. The JSON contains nonempty calibration bins, sampled PR curves, threshold sensitivity at .1/.3/.5/.8, confusion matrices and Brier losses. Test Brier losses for logistic, tree, forest and boosting were .00635, .00500, .00425 and .00417. The rules output a binary action only. Their loss is a binary error fraction, not probability calibration. There is no post-hoc calibration or independent external validation.

### Model-specific trade-offs

- Standardized logistic regression fits additive effects and gives a simple interpretable benchmark. Interactions require feature engineering.
- Depth-five tree with minimum leaf size 20 offers explicit splits. Sparse leaves can be unstable.
- Eighty-tree random forest with minimum leaf size five averages nonlinear splits. It had ten false alerts and fourteen misses on the ordinary test split. Individual paths are harder to explain.
- Histogram boosting uses sixty iterations at most and ten leaf nodes. Its selected threshold reduced false alerts at the cost of more missed synthetic events.

All four models can exploit generator artifacts. The shift split changes several variables at once. High ranking scores do not establish real-world capability, fairness or future calibration. No artifacts are deployed. Defer shadow mode until there is an independently labeled event stream, drift monitoring, privacy review and a hard prohibition on model-controlled posting.
