"""
Request/Response 스키마 - 라벨 처리 및 진단 보고서
"""
from datetime import datetime
from typing import Any
from pydantic import BaseModel, Field


# ========== 1차 업로드: 라벨 처리 Job ==========

class CanonicalInput(BaseModel):
    """한국 canonical 라벨 입력 (기존 형식, 하위 호환)"""
    schema_version: str = "v1"
    fields: dict[str, Any]
    provenance: dict[str, Any] | None = None


class RegulatoryFieldItem(BaseModel):
    """/regulatory-fields 출력의 required_fields 아이템"""
    path: str
    value: Any
    tags: list[str] = []
    reason: str | None = None


class RegulatoryFieldsPayload(BaseModel):
    """/regulatory-fields 출력 전체"""
    country: str
    required_fields: list[RegulatoryFieldItem]
    field_tags: dict[str, Any] = {}
    source: str | None = None


class CreateLabelJobRequest(BaseModel):
    """라벨 Job 생성 요청 (target_country는 query parameter로 전달)"""
    regulatory_fields: RegulatoryFieldsPayload | None = None
    canonical: CanonicalInput | None = None  # 백워드 호환
    base_language: str = "ko"
    target_language: str = "en"
    mapping: dict[str, Any] | None = None
    consistency: dict[str, Any] | None = None

    class Config:
        json_schema_extra = {
            "example": {
                "regulatory_fields": {
                    "country": "KR",
                    "required_fields": [
                        {"path": "제품명", "value": "레몬탄산음료 베이스", "tags": [], "reason": "표시 의무"},
                        {"path": "제조국가", "value": "KR", "tags": [], "reason": "표시 의무"},
                    ],
                    "field_tags": {},
                    "source": "llm",
                },
                "base_language": "ko",
                "target_language": "en",
            }
        }


class CreateLabelJobResponse(BaseModel):
    """라벨 Job 생성 응답 - POST 즉시 번역 및 진단 결과 포함"""
    job_id: str
    target_country: str
    status: str = "DONE"
    translation: dict[str, Any] = Field(..., description="번역된 라벨 데이터")
    diagnosis: dict[str, Any] = Field(..., description="RAG 진단 결과")
    created_at: datetime


# ========== GET 번역 결과 ==========

class GetTranslationResponse(BaseModel):
    """번역 결과 조회 응답 - 번역 데이터만 반환"""
    translation: dict[str, Any]


# ========== GET RAG 진단 결과 ==========

class DiagnosisEvidence(BaseModel):
    """진단 근거"""
    doc_id: str
    article: str | None = None
    snippet: str
    source_url: str | None = None
    score: float | None = None


class DiagnosisItem(BaseModel):
    """진단 항목"""
    field: str
    status: str = Field(..., description="OK / WARNING / VIOLATION / UNKNOWN")
    reason: str | None = None
    evidence: list[DiagnosisEvidence] = []
    suggested_fix: str | None = None
    score: float | None = None


class GetDiagnosisResponse(BaseModel):
    """RAG 진단 결과 조회 응답 - 진단 데이터만 반환"""
    diagnosis: dict[str, Any] = Field(..., description='{"summary": {...}, "results": [DiagnosisItem, ...]} 형태')


# ========== 2차 업로드: 진단 보고서 생성 ==========

class CreateDiagnosisReportRequest(BaseModel):
    """진단 보고서 생성 요청"""
    original_diagnosis: dict[str, Any] = Field(..., description="원본 RAG 진단 결과")
    edited_diagnosis: dict[str, Any] = Field(..., description="사용자가 수정한 진단 결과")
    meta: dict[str, Any] | None = Field(
        None,
        description="메타 정보 (job_id, target_country, edited_by 등)"
    )


class CreateDiagnosisReportResponse(BaseModel):
    """진단 보고서 생성 응답"""
    report_id: str
    report_url: str
    summary: dict[str, Any] = Field(
        ...,
        description="변경 통계 (total_items, modified_items, new_violations, resolved_violations 등)"
    )


# ========== 내부 Job 저장 모델 ==========

class LabelJob(BaseModel):
    """라벨 처리 Job (내부 저장용)"""
    job_id: str
    target_country: str
    created_at: datetime
    status: str = "DONE"
    input: dict[str, Any]
    translation: dict[str, Any] | None = None
    diagnosis: dict[str, Any] | None = None
