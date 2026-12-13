"""Independent synthetic one-instruction-per-profile classification experiment."""

import json, platform
from pathlib import Path
from collections import Counter
import numpy as np
import sklearn
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.linear_model import LogisticRegression
from sklearn.tree import DecisionTreeClassifier
from sklearn.ensemble import RandomForestClassifier, HistGradientBoostingClassifier
from sklearn.metrics import (
    confusion_matrix,
    roc_auc_score,
    average_precision_score,
    precision_recall_curve,
    brier_score_loss,
)
from sklearn.calibration import calibration_curve

seed = 51403
fields = [
    "amount_minor",
    "minute",
    "repeat_hour",
    "declines",
    "recent",
    "new",
    "mean_minor",
    "recoveries",
    "missing",
]
scenarios = [
    "ordinary",
    "high_volume",
    "infrequent",
    "unusual_legitimate",
    "abuse",
    "rapid_drain",
    "anomaly",
]


def dataset(n, stream, shift):
    rng = np.random.default_rng(np.random.SeedSequence([seed, stream]))
    ids = rng.choice(
        7,
        n,
        p=(
            [0.65, 0.12, 0.18, 0.035, 0.006, 0.005, 0.004]
            if not shift
            else [0.54, 0.2, 0.15, 0.08, 0.012, 0.01, 0.008]
        ),
    )

    def sample(values):
        return np.take(values, ids)

    def flag(values):
        return rng.random(n) < sample(values)

    # Financial features are synthetic integer minor units throughout generation.
    amount = rng.integers(
        1, sample([25000, 70000, 15000, 250000, 120000, 190000, 300000])
    )
    recent = flag([0.2, 0.2, 0.05, 0.3, 0.4, 0.88, 0.3])
    new = flag([0.1, 0.03, 0.1, 0.15, 0.6, 0.7, 0.25])
    minute = rng.poisson(sample([1, 11, 0, 2, 9, 4, 2]))
    repeat = rng.poisson(sample([2, 7, 1, 2, 8, 4, 2]))
    denied = rng.poisson(sample([0, 0, 0, 1, 3, 1, 1]))
    recoveries = rng.poisson(sample([0, 0, 0, 0, 1, 0, 2]))
    missing = rng.random(n) < (0.25 if shift else 0.05)
    mean = np.where(missing, 0, rng.integers(200, 20000, n))
    recent &= ~missing
    x = np.column_stack(
        [amount, minute, repeat, denied, recent, new, mean, recoveries, missing]
    )
    risk = (
        (amount >= 100000)
        | (denied >= 3)
        | ((amount >= 50000) & recent & new)
        | (
            (amount >= 10000)
            & (
                (minute >= 10)
                | (repeat >= 5)
                | (recoveries >= 2)
                | ((mean > 0) & (amount > 10 * mean))
            )
        )
    )
    return (
        x,
        (ids >= 4).astype(int),
        risk.astype(int),
        dict(Counter(scenarios[i] for i in ids)),
    )


def metrics(y, p, threshold):
    tn, fp, fn, tp = map(
        int, confusion_matrix(y, p >= threshold, labels=[0, 1]).ravel()
    )
    return dict(
        threshold=float(threshold),
        matrix=[[tn, fp], [fn, tp]],
        precision=tp / max(tp + fp, 1),
        recall=tp / (tp + fn),
        fpr=fp / (fp + tn),
        fnr=fn / (fn + tp),
        f1=2 * tp / max(2 * tp + fp + fn, 1),
    )


def report(y, p, threshold):
    prec, rec, _ = precision_recall_curve(y, p)
    ix = np.unique(np.linspace(0, len(prec) - 1, min(len(prec), 51)).astype(int))
    freq, pred = calibration_curve(y, p, n_bins=10)
    return dict(
        selected=metrics(y, p, threshold),
        sensitivity=[metrics(y, p, t) for t in (0.1, 0.3, 0.5, 0.8)],
        roc_auc=roc_auc_score(y, p),
        average_precision=average_precision_score(y, p),
        brier=brier_score_loss(y, p),
        calibration=list(zip(pred, freq)),
        pr_curve=list(zip(rec[ix], prec[ix])),
    )


sets = {
    k: dataset(n, i, k == "shift")
    for i, (k, n) in enumerate(
        [("train", 12000), ("validation", 4000), ("test", 4000), ("shift", 4000)]
    )
}
result = dict(
    seed=seed,
    numpy=np.__version__,
    sklearn=sklearn.__version__,
    python=platform.python_version(),
    fields=fields,
    counts={k: v[3] for k, v in sets.items()},
    models={},
)
models = {
    "rules": None,
    "logistic": make_pipeline(StandardScaler(), LogisticRegression(max_iter=1000)),
    "tree": DecisionTreeClassifier(max_depth=5, min_samples_leaf=20, random_state=seed),
    "forest": RandomForestClassifier(
        n_estimators=80, min_samples_leaf=5, random_state=seed, n_jobs=1
    ),
    "boost": HistGradientBoostingClassifier(
        max_iter=60, max_leaf_nodes=10, random_state=seed
    ),
}
for name, model in models.items():
    if model is not None:
        model.fit(*sets["train"][:2])

    def score(k):
        x, y, base, _ = sets[k]
        return base if model is None else model.predict_proba(x)[:, 1]

    val = score("validation")
    threshold = (
        0.5
        if model is None
        else max(
            [i / 100 for i in range(1, 100)],
            key=lambda t: metrics(sets["validation"][1], val, t)["f1"],
        )
    )
    result["models"][name] = {
        k: report(sets[k][1], score(k), threshold)
        for k in ("validation", "test", "shift")
    }
    print(
        name,
        threshold,
        [(k, round(r["selected"]["f1"], 4)) for k, r in result["models"][name].items()],
    )
(Path(__file__).resolve().parents[1] / "docs/risk-ml.json").write_text(
    json.dumps(result, indent=2) + "\n"
)
