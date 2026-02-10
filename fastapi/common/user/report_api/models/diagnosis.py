from typing import Optional, List, Any
from pydantic import BaseModel, Field


class DiagnosisSource(BaseModel):
    """RAG 검색 결과 소스 문서"""
    doc_id: str
    file_name: str
    page: Optional[int] = None
    snippet: str
    score: float
    chunk_id: Optional[str] = None


class DiagnosisReference(BaseModel):
    """규정 참조 정보"""
    regulation: str
    guidance: str
    law_excerpt: str
    rationale_text: str
    sources: List[DiagnosisSource] = Field(default_factory=list)


class DiagnosisLocation(BaseModel):
    """이슈 발생 위치"""
    field_id: str
    field_label: str
    section: str
    current_value: Any = None


class DiagnosisIssue(BaseModel):
    """이슈 정보"""
    type: str
    severity: str
    message: str


class DiagnosisAction(BaseModel):
    """AI 제안 수정 액션"""
    type: str
    instruction: str
    current_display: str
    suggested_display: str
    confidence: float


class DiagnosisPatch(BaseModel):
    """패치 정보 (before/after)"""
    applied: bool = False
    field_path: str
    operation: str
    before: Any = None
    after: Any = None
    before_display: str
    after_display: str
    confidence: float


class DiagnosisResult(BaseModel):
    """개별 진단 결과"""
    id: str
    category: str
    severity: str
    location: DiagnosisLocation
    title: str
    issue: DiagnosisIssue
    action: DiagnosisAction
    reference: DiagnosisReference
    patch: DiagnosisPatch
    affected_tags: List[str] = Field(default_factory=list)


class DiagnosisSummary(BaseModel):
    """진단 요약"""
    total_items: int
    pass_items: int
    warning_items: int
    critical_items: int
    missing_items: int


class Diagnosis(BaseModel):
    """진단 결과 전체"""
    product_name: str
    target_country: str
    label_language: str
    ui_language: str = "ko"
    summary: DiagnosisSummary
    results: List[DiagnosisResult] = Field(default_factory=list)
    diagnosed_at: Optional[str] = None
    diagnosis_engine_version: Optional[str] = None
