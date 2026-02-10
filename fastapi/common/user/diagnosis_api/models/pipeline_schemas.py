from enum import Enum
from datetime import datetime
from typing import Any
from pydantic import BaseModel, Field


class PipelineStatus(str, Enum):
    """파이프라인 전체 상태"""
    PENDING = "PENDING"
    RUNNING = "RUNNING"
    DONE = "DONE"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class PipelineStepName(str, Enum):
    """파이프라인 단계명"""
    SCHEMA = "SCHEMA"
    TRANSLATE = "TRANSLATE"
    RAG = "RAG"
    CHECKLIST = "CHECKLIST"
    TAGGING = "TAGGING"
    REPORT = "REPORT"


class PipelineStepStatus(BaseModel):
    """개별 단계 상태"""
    name: PipelineStepName
    status: PipelineStatus
    started_at: datetime | None = None
    finished_at: datetime | None = None
    error_message: str | None = None


class CanonicalInput(BaseModel):
    """한국어 기준 canonical 라벨 입력"""
    schema_version: str = "v1"
    base_language: str = "ko"
    fields: dict[str, Any]
    provenance: dict[str, Any] | None = None


class PipelineInput(BaseModel):
    """파이프라인 전체 입력"""
    canonical: CanonicalInput
    consistency: dict[str, Any] | None = None
    report_text: str | None = None


class PipelineOptions(BaseModel):
    """파이프라인 실행 옵션"""
    run_translation: bool = True
    run_rag: bool = True
    run_checklist: bool = True


# ========== RAG v2 모델 (UI 친화적 구조) ==========

class ErrorLocation(BaseModel):
    """에러 위치 정보"""
    field_id: str = Field(..., description="내부 공통 키 (예: ingredient_specification_list)")
    field_label: str = Field(..., description="타겟 국가 언어 필드명 (예: Ingredients)")
    section: str = Field(..., description="상단 탭/카테고리 (예: 알레르겐, 영양·단위)")
    current_value: Any = Field(..., description="현재 값 (실제 타입 그대로)")


class ErrorIssue(BaseModel):
    """에러 이슈"""
    type: str = Field(..., description="incorrect / missing / format")
    severity: str = Field(..., description="pass / warning / critical")
    message: str = Field(..., description="한국어 이슈 설명")


class ErrorAction(BaseModel):
    """에러 수정 방법"""
    type: str = Field(..., description="add / replace / remove / reformat")
    instruction: str = Field(..., description="한국어 수정 가이드")
    current_display: str | None = Field(None, description="현재 값 (사람 읽기용)")
    suggested_display: str = Field(..., description="권장 값 (사람 읽기용)")
    confidence: float | None = Field(None, description="신뢰도 (0.0~1.0)")


class ErrorSource(BaseModel):
    """에러 근거 출처"""
    doc_id: str
    chunk_id: str
    file_name: str | None = Field(None, description="원본 파일명 (예: 21_CFR_101_4_en.pdf)")
    page: int | None = Field(None, description="페이지 번호")
    snippet: str = Field(..., description="발췌문")
    score: float


class ErrorReference(BaseModel):
    """에러 근거 및 규정"""
    regulation: str = Field(..., description="규정 번호 (예: 21 CFR 101.4(b)(2))")
    guidance: str = Field(..., description="한국어 가이드 요약")
    law_excerpt: str | None = Field(None, description="법 조문 원문 발췌")
    rationale_text: str | None = Field(None, description="왜 이렇게 수정해야 하는지 한국어 설명")
    sources: list[ErrorSource] = Field(default_factory=list)


class AutoFixPatch(BaseModel):
    """자동 수정 패치 정보 v3 - 사용자 선택 가능"""
    applied: bool = Field(False, description="적용 여부 (기본 false, 사용자가 체크박스로 선택)")
    field_path: str = Field(..., description="패치 대상 필드 경로 (예: allergen_statement)")
    operation: str = Field(..., description="add / replace / remove / reformat")
    before: Any = Field(..., description="현재 값 (실제 타입 그대로)")
    after: Any = Field(..., description="수정 후 값 (실제 타입 그대로)")
    before_display: str = Field(..., description="현재 값 (사람 읽기용)")
    after_display: str = Field(..., description="수정 후 값 (사람 읽기용)")
    confidence: float = Field(..., description="신뢰도 (0.0~1.0)")


class ComplianceError(BaseModel):
    """규제 준수 에러 v2 (UI 친화적)"""
    id: str = Field(..., description="에러 고유 ID (예: err_0001)")
    category: str = Field(..., description="카테고리/탭 (예: 알레르겐, 영양·단위)")
    severity: str = Field(..., description="pass / warning / critical / missing")

    location: ErrorLocation
    title: str = Field(..., description="카드 제목 (타겟 언어)")
    issue: ErrorIssue
    action: ErrorAction
    reference: ErrorReference
    patch: AutoFixPatch | None = Field(None, description="자동 수정 패치 (항상 제공)")
    affected_tags: list[str] = Field(default_factory=list)


class DiagnosisSummary(BaseModel):
    """진단 요약 통계"""
    total_items: int = Field(..., description="전체 진단 항목 수")
    pass_items: int = Field(0, description="통과 항목 수")
    warning_items: int = Field(0, description="경고 항목 수")
    critical_items: int = Field(0, description="치명적 항목 수")
    missing_items: int = Field(0, description="누락 항목 수")


class RagResult(BaseModel):
    """RAG 진단 결과 v2"""
    product_name: str | None = None
    target_country: str
    label_language: str = Field("en", description="라벨 언어 (en, ko 등)")
    ui_language: str = Field("ko", description="UI 언어 (ko)")

    summary: DiagnosisSummary
    results: list[ComplianceError] = Field(
        default_factory=list,
        description="진단 결과 (Pass 포함 전체 필드)"
    )


# ========== 기존 체크리스트/태깅 모델 (유지) ==========

class ChecklistItem(BaseModel):
    """체크리스트 항목"""
    field: str
    requirement: str
    status: str = Field(..., description="YES / NO / PARTIAL / UNKNOWN")
    risk_level: str = Field(..., description="LOW / MEDIUM / HIGH / CRITICAL")
    notes: str | None = None


class ChecklistResult(BaseModel):
    """체크리스트 결과"""
    items: list[ChecklistItem] = []


class TagInfo(BaseModel):
    """태그 정보"""
    tag: str
    related_tags: list[str] = []
    highlights: list[str] = []


class TaggingResult(BaseModel):
    """태깅 결과"""
    tags: list[TagInfo] = []


class FinalReport(BaseModel):
    """최종 보고서"""
    summary: str
    overall_status: str
    violations: list[dict[str, Any]] = []
    warnings: list[dict[str, Any]] = []
    recommendations: list[str] = []


class PipelineResult(BaseModel):
    """파이프라인 전체 결과"""
    converted_schema: dict[str, Any] | None = None
    translation: dict[str, Any] | None = None
    rag_diagnosis: RagResult | None = None
    checklist: ChecklistResult | None = None
    tags: TaggingResult | None = None
    final_report: FinalReport | None = None


class PipelineJob(BaseModel):
    """파이프라인 작업"""
    id: str
    input: PipelineInput
    target_country: str
    status: PipelineStatus
    steps: list[PipelineStepStatus]
    result: PipelineResult | None = None
    created_at: datetime
    started_at: datetime | None = None
    updated_at: datetime


# API Request/Response 모델

class PipelineRunRequest(BaseModel):
    """파이프라인 실행 요청 - input_sample.json 형식 (target_country는 Query Parameter)"""
    base_language: str = "ko"
    target_language: str | None = None
    mapping: dict[str, Any] | None = None
    consistency: dict[str, Any] | None = None
    canonical: dict[str, Any]  # canonical 전체 객체
    options: PipelineOptions = PipelineOptions()

    class Config:
        json_schema_extra = {
            "example": {
                "base_language": "ko",
                "canonical": {
                    "schema_version": "v1",
                    "fields": {
                        "제품명_영문": "Lemon Sparkling Drink",
                        "원재료명_목록": ["정제수", "백설탕", "레몬농축액"],
                        "유통기한": "제조일자부터 12개월"
                    },
                    "provenance": {"제품명_영문": ["spec.xlsx:제품COA"]}
                },
                "consistency": {"status": "INCONSISTENT"}
            }
        }


class PipelineRunResponse(BaseModel):
    """파이프라인 실행 응답"""
    pipeline_id: str
    status: PipelineStatus
    created_at: datetime


class PipelineStatusResponse(BaseModel):
    """파이프라인 상태 조회 응답"""
    pipeline_id: str
    overall_status: PipelineStatus
    steps: list[PipelineStepStatus]
    started_at: datetime | None = None
    updated_at: datetime


class PipelineResultResponse(BaseModel):
    """파이프라인 결과 조회 응답"""
    pipeline_id: str
    status: PipelineStatus
    input: PipelineInput
    converted_schema: dict[str, Any] | None = None
    translation: dict[str, Any] | None = None
    rag_diagnosis: RagResult | None = None
    checklist: ChecklistResult | None = None
    tags: TaggingResult | None = None
    final_report: FinalReport | None = None


class PipelineStopResponse(BaseModel):
    """파이프라인 중단 응답"""
    pipeline_id: str
    status: PipelineStatus


class PipelineRerunRequest(BaseModel):
    """파이프라인 재실행 요청"""
    from_step: PipelineStepName | None = None


class PipelineRerunResponse(BaseModel):
    """파이프라인 재실행 응답"""
    pipeline_id: str
    status: PipelineStatus


# ========== 새로운 간소화된 API 스키마 ==========

class TranslationDiagnosisResponse(BaseModel):
    """번역 & 진단 응답"""
    target_country: str
    translation: dict[str, Any]
    diagnosis: RagResult


class DiagnosisResult(BaseModel):
    """사용자가 수정한 진단 결과"""
    original: RagResult = Field(..., description="원본 RAG 진단 결과")
    modified: RagResult = Field(..., description="사용자가 수정한 진단 결과")
    changes: list[dict[str, Any]] = Field(default_factory=list, description="변경 사항 목록")


class ReportResponse(BaseModel):
    """보고서 생성 응답"""
    report_url: str
    summary: dict[str, Any]
