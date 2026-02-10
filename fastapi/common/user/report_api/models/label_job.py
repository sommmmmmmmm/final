from typing import Optional, Dict, Any
from pydantic import BaseModel, Field
from .diagnosis import Diagnosis


class Translation(BaseModel):
    """번역 결과"""
    fields: Dict[str, Any] = Field(default_factory=dict)
    target_country: str
    translated_at: Optional[str] = None


class LabelJob(BaseModel):
    """라벨 작업 전체 데이터"""
    job_id: str
    input_original: Dict[str, Any] = Field(default_factory=dict)  # 한글 원본
    translation: Optional[Translation] = None
    diagnosis: Optional[Diagnosis] = None
    created_at: Optional[str] = None
    updated_at: Optional[str] = None
    status: str = "created"


class AppliedPatchesRequest(BaseModel):
    """사용자 선택 요청 모델"""
    applied_patches: Dict[str, bool]
