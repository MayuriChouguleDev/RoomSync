"""Content-based nearest-neighbour ranking. The data consists of current, self-reported
preference alignment factors, not historic outcome labels. No sensitive profile text
or contact information is sent to this process."""
import math
from typing import Any
try:
    import numpy as np
    from sklearn.neighbors import NearestNeighbors
except ImportError:
    np = None
    NearestNeighbors = None

def rank(candidates: list[dict[str, Any]]) -> list[dict[str, Any]]:
    if not candidates:
        return []
    vectors = []
    ideal = None
    for c in candidates:
        factors = c["factors"]
        if not factors or len(factors) > 24:
            raise ValueError("Invalid factors")
        weights = [float(f["weight"]) for f in factors]
        if sum(weights) <= 0 or any(w <= 0 or w > 100 for w in weights):
            raise ValueError("Invalid weights")
        scale = [math.sqrt(w / sum(weights)) for w in weights]
        v = [scale[i] * (max(0.0, min(100.0, float(f["score"]))) / 100) for i, f in enumerate(factors)]
        if ideal is None:
            ideal = scale
        elif ideal != scale:
            raise ValueError("Candidates must share the same factor structure")
        vectors.append(v)
    if NearestNeighbors is not None:
        # Each candidate is an observation, ideal preferences are the query.
        knn = NearestNeighbors(n_neighbors=len(candidates), metric="euclidean", algorithm="brute")
        knn.fit(np.array(vectors, dtype=float))
        distances, indices = knn.kneighbors(np.array([ideal], dtype=float))
        pairs = zip(indices[0].tolist(), distances[0].tolist())
    else:
        # Numerically equivalent KNN algorithm (small deployments without NumPy).
        pairs = sorted(enumerate(math.dist(ideal, v) for v in vectors), key=lambda t:t[1])
    return [{"id": int(candidates[i]["id"]), "score": round(max(0.0, min(1.0, 1-distance))*100), "distance": round(float(distance), 5)} for i,distance in pairs]
