import requests
from typing import Any


class QdrantRestClient:
    """Qdrant REST API 클라이언트 (read-only 검색 전용)"""

    def __init__(self, url: str, timeout: int = 30):
        self.base_url = url.rstrip("/")
        self.timeout = timeout
        self.session = requests.Session()
        self.session.headers.update({"Content-Type": "application/json"})

    def get_collections(self) -> dict[str, Any]:
        """컬렉션 목록 조회"""
        response = self.session.get(
            f"{self.base_url}/collections",
            timeout=self.timeout,
        )
        response.raise_for_status()
        return response.json()

    def search(
        self,
        collection_name: str,
        query_vector: list[float],
        limit: int = 5,
        filter_dict: dict[str, Any] | None = None,
        with_payload: bool = True,
    ) -> dict[str, Any]:
        """벡터 유사도 검색"""
        payload = {
            "vector": query_vector,
            "limit": limit,
            "with_payload": with_payload,
        }

        if filter_dict:
            payload["filter"] = filter_dict

        response = self.session.post(
            f"{self.base_url}/collections/{collection_name}/points/search",
            json=payload,
            timeout=self.timeout,
        )
        response.raise_for_status()
        return response.json()
