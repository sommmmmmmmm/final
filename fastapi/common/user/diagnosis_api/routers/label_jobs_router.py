# === 라벨 처리 API ===
# 한국 canonical → 번역(가운데 패널) → 진단(오른쪽 패널)

from fastapi import APIRouter, HTTPException, Depends, Body, Query
from diagnosis_api.models.schemas import (
    CreateLabelJobRequest,
    CreateLabelJobResponse,
    GetTranslationResponse,
    GetDiagnosisResponse,
    CanonicalInput,
    RegulatoryFieldsPayload,
)
from diagnosis_api.services.job_store import get_job_store, JobStore
from diagnosis_api.services.translation_service import translate_schema
from diagnosis_api.services.rag_service import run_rag_diagnosis
from diagnosis_api.config import Settings, get_settings


router = APIRouter(prefix="/label-jobs", tags=["Diagnosis"])


def _regulatory_to_canonical(reg: RegulatoryFieldsPayload) -> dict:
    """Convert /regulatory-fields output to canonical-like schema for translation/diagnosis."""
    fields = {item.path: item.value for item in reg.required_fields}
    field_tags = {item.path: item.tags for item in reg.required_fields if item.tags}
    return {
        "schema_version": "v1",
        "fields": fields,
        "field_tags": field_tags,
        "source": reg.source or "llm",
        "country": reg.country,
    }


@router.post("", response_model=CreateLabelJobResponse)
def create_label_job(
    target_country: str = Query(..., description="대상 국가 코드 (EU, US, JP, CN 등)"),
    request: CreateLabelJobRequest = Body(...),
    store: JobStore = Depends(get_job_store),
    settings: Settings = Depends(get_settings),
):
    """
    Step 1: 라벨 처리 Job 생성 (번역 + 진단 즉시 반환)

    Query: target_country (대상 국가 코드)
    Body: /regulatory-fields 응답 형식 {"regulatory_fields": {"required_fields": [...], ...}}
          (기존 canonical 입력도 계속 지원)

    실행 순서:
    1. 번역 (한국어 → 대상 국가 언어, 카테고리 메타정보 포함)
    2. RAG 진단 (Qdrant 검색 + LLM 분석, patch 생성)
    3. Job 저장 및 반환
    """
    try:
        target_country = target_country.upper()
        print(f"\n[LabelJob] {target_country} 라벨 처리 시작...")

        # 입력 변환: 우선 new 규제 필드 → canonical 변환, 없으면 기존 canonical 사용
        if request.regulatory_fields:
            canonical_data = _regulatory_to_canonical(request.regulatory_fields)
        elif request.canonical:
            canonical_data = request.canonical.model_dump()
        else:
            raise HTTPException(status_code=400, detail="regulatory_fields 또는 canonical 입력이 필요합니다.")

        # Step 1: 번역 (OpenAI GPT-4o-mini)
        print(f"[LabelJob] 1/2 번역 중...")
        translation = translate_schema(
            canonical_data,
            target_country,
            settings.openai_api_key
        )

        # Step 2: RAG 진단 (Qdrant + LLM)
        print(f"[LabelJob] 2/2 규제 진단 중...")
        diagnosis_result = run_rag_diagnosis(
            translation,
            target_country,
            settings
        )

        # Step 3: Job 저장
        input_data = {
            "target_country": target_country,
            "base_language": request.base_language,
            "target_language": request.target_language,
            "canonical": canonical_data,
            "mapping": request.mapping,
            "consistency": request.consistency,
            "regulatory_fields": request.regulatory_fields.model_dump() if request.regulatory_fields else None,
        }

        job = store.create_job(
            target_country=target_country,
            input_data=input_data,
            translation=translation,
            diagnosis=diagnosis_result.model_dump(),
        )

        print(f"[LabelJob] Job {job.job_id} 생성 완료\n")

        return CreateLabelJobResponse(
            job_id=job.job_id,
            target_country=job.target_country,
            status=job.status,
            translation=translation,
            diagnosis=diagnosis_result.model_dump(),
            created_at=job.created_at,
        )

    except HTTPException:
        raise
    except Exception as e:
        print(f"[LabelJob] 에러 발생: {e}")
        raise HTTPException(status_code=500, detail=str(e))


@router.get("/{job_id}/translation", response_model=GetTranslationResponse)
def get_translation(
    job_id: str,
    store: JobStore = Depends(get_job_store),
):
    """
    번역 결과만 조회 (가운데 패널 데이터)

    Job ID로 저장된 번역 결과 조회
    """
    job = store.get_job(job_id)
    if not job:
        raise HTTPException(status_code=404, detail=f"Job {job_id}를 찾을 수 없습니다")

    return GetTranslationResponse(
        translation=job.translation or {},
    )


@router.get("/{job_id}/diagnosis", response_model=GetDiagnosisResponse)
def get_diagnosis(
    job_id: str,
    store: JobStore = Depends(get_job_store),
):
    """
    진단 결과만 조회 (오른쪽 패널 데이터)

    Job ID로 저장된 RAG 진단 결과 조회
    """
    job = store.get_job(job_id)
    if not job:
        raise HTTPException(status_code=404, detail=f"Job {job_id}를 찾을 수 없습니다")

    return GetDiagnosisResponse(
        diagnosis=job.diagnosis or {},
    )
