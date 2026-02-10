from typing import Any, Optional, TYPE_CHECKING, List

import requests

from settings import get_settings

if TYPE_CHECKING:  # pragma: no cover
    from FlagEmbedding import BGEM3FlagModel

_embedding_service = None
_http_session: Optional[requests.Session] = None
_model: Optional["BGEM3FlagModel"] = None


def _get_http_session() -> requests.Session:
    """Reuse HTTP connections when hitting a remote embedding service."""
    global _http_session
    if _http_session is None:
        _http_session = requests.Session()
    return _http_session


def _get_embedding_model(model_name: str) -> "BGEM3FlagModel":
    """Lazy-load the local BGE model once."""
    global _model
    if _model is None:
        from FlagEmbedding import BGEM3FlagModel  # type: ignore

        print(f"[Embedding] Loading local BGE model: {model_name}")
        _model = BGEM3FlagModel(model_name)
        print("[Embedding] Local BGE model ready")
    return _model


class EmbeddingService:
    """BGE-M3 embeddings with local (default) or remote HTTP fallback."""

    def __init__(self, service_url: str | None = None, timeout: int | float | None = None):
        settings = get_settings()

        self.service_url = service_url if service_url is not None else (settings.bge_service_url or "")
        self.timeout = timeout if timeout is not None else settings.bge_service_timeout
        self.model_name = settings.bge_model_name
        self.embedding_batch_size = max(getattr(settings, "embedding_batch_size", 2), 1)
        self.embedding_max_input_chars = getattr(settings, "embedding_max_input_chars", 2000)

        if self.service_url:
            print(f"[Embedding] Using remote BGE service: {self.service_url} (timeout={self.timeout}s)")
        else:
            print(f"[Embedding] Using local BGE model: {self.model_name}")

    @staticmethod
    def _extract_embeddings(data: Any, expected: int) -> list[list[float]]:
        """Handle multiple service response formats."""
        if isinstance(data, dict):
            if "embeddings" in data:
                embeddings = data["embeddings"]
            elif "data" in data:
                data_field = data["data"]
                if (
                    isinstance(data_field, list)
                    and data_field
                    and isinstance(data_field[0], dict)
                    and "embedding" in data_field[0]
                ):
                    embeddings = [item.get("embedding") for item in data_field]
                else:
                    embeddings = data_field
            else:
                raise ValueError("Unexpected response format from BGE service")
        elif isinstance(data, list):
            embeddings = data
        else:
            raise ValueError("Unexpected response format from BGE service")

        if not isinstance(embeddings, list):
            raise ValueError("Unexpected response format from BGE service")

        try:
            vectors = [list(map(float, emb)) for emb in embeddings]
        except Exception as e:  # pragma: no cover - defensive
            raise ValueError("Unexpected embedding payload from BGE service") from e

        if len(vectors) != expected:
            raise ValueError("BGE service returned unexpected number of embeddings")

        return vectors

    def _prepare_texts(self, texts: list[str]) -> list[str]:
        prepared = []
        for text in texts:
            normalized = text.strip()
            if len(normalized) > self.embedding_max_input_chars:
                normalized = normalized[: self.embedding_max_input_chars]
            prepared.append(normalized)
        return prepared

    def _embed_remote(self, texts: list[str]) -> list[list[float]]:
        session = _get_http_session()
        payload = {"inputs": texts}

        try:
            response = session.post(self.service_url, json=payload, timeout=self.timeout)
            response.raise_for_status()
        except Exception as e:
            print(f"[Embedding] Error calling BGE service: {e}")
            raise

        return self._extract_embeddings(response.json(), expected=len(texts))

    def _embed_local(self, texts: list[str]) -> list[list[float]]:
        model = _get_embedding_model(self.model_name)
        output = model.encode(
            texts,
            batch_size=self.embedding_batch_size,
            max_length=8192,
        )
        if isinstance(output, dict):
            dense_vecs = output.get("dense_vecs")
            if dense_vecs is None:
                dense_vecs = output.get("sentence_embedding")
        else:
            dense_vecs = output

        if dense_vecs is None:
            raise ValueError("Local BGE model did not return embeddings")

        # Normalize to list[list[float]]
        if hasattr(dense_vecs, "tolist"):
            dense_vecs = dense_vecs.tolist()

        vectors: list[list[float]] = []
        if dense_vecs and isinstance(dense_vecs[0], (float, int)):
            vectors.append([float(x) for x in dense_vecs])
        else:
            for vec in dense_vecs:
                if hasattr(vec, "tolist"):
                    vec = vec.tolist()
                vectors.append([float(x) for x in vec])

        if len(vectors) != len(texts):
            raise ValueError("Local BGE returned unexpected number of embeddings")
        return vectors

    def _encode(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []

        prepared = self._prepare_texts(texts)

        # Split into batches to control memory usage.
        batch_size = max(self.embedding_batch_size, 1)
        batches: List[List[str]] = [
            prepared[i : i + batch_size] for i in range(0, len(prepared), batch_size)
        ]

        vectors: list[list[float]] = []
        for batch in batches:
            try:
                if self.service_url:
                    batch_vectors = self._embed_remote(batch)
                else:
                    batch_vectors = self._embed_local(batch)
            except Exception as e:
                # 네트워크/서비스 실패 시 로컬 모델로 한 번 더 시도
                if self.service_url:
                    print(f"[Embedding] Remote BGE failed, falling back to local model: {e}")
                    self.service_url = ""
                    batch_vectors = self._embed_local(batch)
                else:
                    raise
            vectors.extend(batch_vectors)
        return vectors

    def encode(self, text: str) -> list[float]:
        """Embed a single text string."""
        embeddings = self._encode([text])
        return embeddings[0]

    def encode_batch(self, texts: list[str]) -> list[list[float]]:
        """Embed a batch of texts."""
        return self._encode(texts)


def get_embedding_service(service_url: str | None = None, timeout: int | float | None = None) -> EmbeddingService:
    """Return a singleton EmbeddingService instance."""
    global _embedding_service
    if _embedding_service is None:
        _embedding_service = EmbeddingService(service_url=service_url, timeout=timeout)
    return _embedding_service
