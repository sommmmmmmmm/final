# === 디버그 API ===
# 개발용 테스트 엔드포인트 (번역, 임베딩, Qdrant 연결 테스트)

from fastapi import APIRouter, HTTPException, Depends, Body
from diagnosis_api.config import Settings, get_settings
from diagnosis_api.services.translation_service import translate_schema
from diagnosis_api.services.embeddings import get_embedding_service
from diagnosis_api.services.qdrant_client import QdrantRestClient


router = APIRouter(prefix="/api/v1/debug", tags=["Diagnosis-Test"])


@router.post("/test-translation")
def test_translation(
    schema: dict = Body(...),
    target_country: str = Body(...),
    settings: Settings = Depends(get_settings),
):
    """번역 테스트 (개발용) - 카테고리 메타정보 포함 여부 확인"""
    try:
        result = translate_schema(schema, target_country, settings.openai_api_key)
        return {
            "success": True,
            "result": result,
            "target_language": result.get("target_language"),
            "field_count": len(result.get("fields", {})),
            "sample_fields": dict(list(result.get("fields", {}).items())[:3])
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))


@router.post("/test-embedding")
def test_embedding(
    text: str = Body(...),
    settings: Settings = Depends(get_settings),
):
    """BGE-M3 임베딩 테스트 (개발용)"""
    try:
        embedding_service = get_embedding_service(settings.bge_service_url, settings.bge_service_timeout)
        vector = embedding_service.encode(text)
        return {
            "success": True,
            "text": text,
            "vector_length": len(vector),
            "vector_sample": vector[:10]  # 샘플: 첫 10개 값
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))


@router.get("/test-qdrant")
def test_qdrant(
    target_country: str,
    settings: Settings = Depends(get_settings),
):
    """Qdrant 연결 및 국가별 규제 데이터 존재 확인 (개발용)"""
    try:
        client = QdrantRestClient(url=settings.qdrant_url, timeout=10)

        # 컬렉션 존재 확인
        collections = client.get_collections()
        collection_names = [c["name"] for c in collections.get("result", {}).get("collections", [])]

        if settings.qdrant_collection not in collection_names:
            raise HTTPException(
                status_code=404,
                detail=f"컬렉션 '{settings.qdrant_collection}'을 찾을 수 없습니다"
            )

        # 국가별 규제 데이터 확인
        test_result = client.search(
            collection_name=settings.qdrant_collection,
            query_vector=[0.0] * settings.embedding_dim,  # Dummy vector
            limit=5,
            filter_dict={
                "must": [{"key": "country_code", "match": {"value": target_country.upper()}}]
            },
            with_payload=True,
        )

        hits = test_result.get("result", [])

        if not hits:
            return {
                "success": False,
                "message": f"국가 '{target_country}'의 규제 데이터를 찾을 수 없습니다",
                "available_collections": collection_names
            }

        # 샘플 문서 추출
        sample_docs = []
        for hit in hits[:3]:
            payload = hit.get("payload", {})
            sample_docs.append({
                "doc_id": payload.get("doc_id"),
                "country_code": payload.get("country_code"),
                "file_name": payload.get("file_name"),
                "text_preview": payload.get("text", "")[:100]
            })

        return {
            "success": True,
            "collection": settings.qdrant_collection,
            "target_country": target_country.upper(),
            "document_count": len(hits),
            "sample_documents": sample_docs
        }

    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))
