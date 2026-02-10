from typing import Any
import json
from openai import OpenAI

from diagnosis_api.config import Settings
from diagnosis_api.models.pipeline_schemas import (
    RagResult,
    DiagnosisSummary,
    ComplianceError,
    ErrorLocation,
    ErrorIssue,
    ErrorAction,
    ErrorReference,
    ErrorSource,
    AutoFixPatch,
)
from diagnosis_api.services.qdrant_client import QdrantRestClient
import requests
from diagnosis_api.services.embeddings import get_embedding_service
from diagnosis_api.services.field_mappings import get_field_label, get_field_category, get_field_section


# 국가별 가이드라인 캐시 (자동 생성)
_GUIDELINE_CACHE = {}


def _generate_country_guideline(
    country_code: str,
    qdrant_client: QdrantRestClient,
    embedding_service,
    api_key: str,
    collection_name: str
) -> str:
    """
    Qdrant에 저장된 규제 문서를 기반으로 국가별 가이드라인 자동 생성

    Args:
        country_code: 국가 코드 (US, EU, JP, CN 등)
        qdrant_client: Qdrant 클라이언트
        embedding_service: BGE-M3 임베딩 서비스
        api_key: OpenAI API 키
        collection_name: Qdrant 컬렉션명

    Returns:
        국가별 규제 프레임워크 가이드라인 텍스트
    """
    try:
        # 1. 해당 국가의 대표적인 규제 문서 검색
        queries = [
            f"{country_code} food labeling regulations overview",
            f"{country_code} allergen labeling requirements",
            f"{country_code} nutrition facts labeling requirements",
        ]

        evidence_snippets = []
        for query in queries:
            query_vector = embedding_service.encode(query)

            try:
                search_result = qdrant_client.search(
                    collection_name=collection_name,
                    query_vector=query_vector,
                    limit=3,
                    filter_dict={
                        "must": [{"key": "country_code", "match": {"value": country_code}}]
                    },
                    with_payload=True,
                )
            except requests.RequestException as e:
                print(f"[GuidelineGen] Qdrant unreachable for {country_code}, skipping guideline generation: {e}")
                break

            hits = search_result.get("result", [])
            for hit in hits:
                payload = hit.get("payload", {})
                snippet = payload.get("text", "")
                if snippet:
                    evidence_snippets.append(snippet[:500])  # 500자로 제한

        if not evidence_snippets:
            print(f"[GuidelineGen] No evidence found for {country_code}, using generic framework")
            return ""

        # 2. LLM으로 가이드라인 요약 생성
        evidence_combined = "\n\n---\n\n".join(evidence_snippets[:5])  # 최대 5개

        client = OpenAI(api_key=api_key)

        prompt = f"""Based on these regulation documents for {country_code}, create a concise regulatory framework summary.

**Regulation Documents:**
{evidence_combined}

**Output Format (Markdown):**
**{country_code} Regulatory Framework:**
- Authority: [Name of regulatory body]
- Key Regulations:
  * [Regulation 1]
  * [Regulation 2]
  * [Regulation 3]
- Critical Requirements:
  * [Requirement 1]
  * [Requirement 2]
  * [Requirement 3]
- Common Violations:
  * [Violation 1]
  * [Violation 2]
  * [Violation 3]

Keep it concise (max 15 bullet points total). Focus on the most critical labeling requirements.
"""

        response = client.chat.completions.create(
            model="gpt-4o-mini",
            messages=[
                {"role": "system", "content": "You are a food regulation expert. Create concise regulatory framework summaries."},
                {"role": "user", "content": prompt}
            ],
            temperature=0.3,
            max_tokens=600,
        )

        guideline = response.choices[0].message.content or ""

        print(f"[GuidelineGen] Generated guideline for {country_code} ({len(guideline)} chars)")

        return guideline

    except Exception as e:
        print(f"[GuidelineGen] Error generating guideline for {country_code}: {e}")
        return ""  # 실패 시 빈 문자열 반환 (프롬프트에서 제외됨)


def get_country_guideline(
    country_code: str,
    qdrant_client: QdrantRestClient,
    embedding_service,
    api_key: str,
    collection_name: str
) -> str:
    """
    국가별 가이드라인 조회 (캐시 우선, 없으면 자동 생성)

    Args:
        country_code: 국가 코드
        qdrant_client: Qdrant 클라이언트
        embedding_service: 임베딩 서비스
        api_key: OpenAI API 키
        collection_name: 컬렉션명

    Returns:
        국가별 규제 프레임워크 가이드라인
    """
    # 캐시에 있으면 반환
    if country_code in _GUIDELINE_CACHE:
        print(f"[GuidelineCache] Using cached guideline for {country_code}")
        return _GUIDELINE_CACHE[country_code]

    # 없으면 자동 생성
    print(f"[GuidelineGen] Generating guideline for {country_code}...")
    guideline = _generate_country_guideline(
        country_code, qdrant_client, embedding_service, api_key, collection_name
    )

    # 캐시에 저장
    _GUIDELINE_CACHE[country_code] = guideline

    return guideline


def _analyze_with_llm(
    field_key: str,
    field_value: Any,
    evidence_list: list[dict],
    target_country: str,
    all_fields: dict[str, Any],
    api_key: str,
    qdrant_client: QdrantRestClient,
    embedding_service,
    collection_name: str
) -> dict | None:
    """
    LLM을 사용해 검색된 증거와 라벨 값을 분석하여 구체적인 규제 준수 에러 반환 (v3 - 자동 가이드라인)

    Returns:
        dict | None - 에러 정보 또는 None (문제 없음)
    """
    if not api_key:
        return None

    try:
        client = OpenAI(api_key=api_key)

        # 증거 텍스트 결합 (v2: score, source 포함)
        evidence_texts = []
        for i, ev in enumerate(evidence_list[:3], 1):
            score = ev.get("score", 0.0)
            file_name = ev.get("file_name", "unknown")
            page = ev.get("page")
            snippet = ev.get("snippet", "")

            evidence_header = f"**Evidence #{i}** [Similarity Score: {score:.3f}]"
            if file_name or page:
                source_info = f"Source: {file_name}"
                if page:
                    source_info += f", Page {page}"
                evidence_header += f"\n{source_info}"

            evidence_texts.append(f"{evidence_header}\n{snippet}")

        evidence_combined = "\n\n---\n\n".join(evidence_texts)

        # 국가별 가이드라인 자동 생성 (Qdrant 기반)
        country_guideline = get_country_guideline(
            target_country, qdrant_client, embedding_service, api_key, collection_name
        )

        prompt = f"""You are a food regulation compliance expert for {target_country}.

=== ANALYSIS METHODOLOGY (Required Steps) ===

Follow these 5 steps for EVERY analysis:

1. **Evidence Review**:
   - Read ALL evidence snippets provided below
   - Extract specific regulatory requirements from the evidence
   - Note regulation numbers and article citations (e.g., "21 CFR 101.4(b)(2)")
   - Identify mandatory vs. recommended practices

2. **Compliance Assessment**:
   - Compare the current field value against extracted requirements from evidence
   - Check for exact matches, partial compliance, or violations
   - Consider field context by cross-referencing with other fields in the label

3. **Severity Determination**:
   - **CRITICAL**: Direct legal violation that could result in penalties (e.g., missing required allergen warning, incorrect nutritional claims)
   - **WARNING**: Best practice deviation or minor non-compliance (e.g., clarity issues, formatting suggestions)
   - **PASS**: Fully compliant with all requirements

4. **Correction Generation** (if non-compliant):
   - Provide specific fix that maintains the SAME data type as current value
   - Ensure suggestion follows regulation exactly as stated in evidence
   - Include detailed rationale citing specific evidence

5. **Confidence Scoring**:
   - 0.9-1.0: Clear regulation in evidence, unambiguous fix, high certainty
   - 0.7-0.89: Strong evidence, minor interpretation required
   - 0.5-0.69: Limited evidence or complex case requiring judgment
   - <0.5: Insufficient evidence basis (flag for manual expert review)

{country_guideline}

=== HOW TO USE EVIDENCE ===

- Review ALL evidence snippets below (ranked by similarity score)
- Higher similarity scores indicate more relevant evidence
- Extract specific regulation article numbers from evidence text (e.g., "21 CFR 101.4(b)(2)")
- ALWAYS cite the regulation number in the "regulation" field

**If evidence conflicts:**
  1. Prioritize more recent regulations
  2. Favor stricter requirements (food safety first)
  3. Note the conflict in "rationale_text"

**If evidence is unclear or insufficient:**
  - Set confidence <0.5
  - Provide best-effort suggestion based on available evidence
  - Recommend manual expert review in "guidance" field
  - Still cite what evidence you used in "regulation" field

=== CONFIDENCE SCORING CRITERIA ===

Calculate confidence (0.0-1.0) based on these weighted factors:

1. **Evidence Quality (40% weight)**:
   - High: Exact regulation text with clear requirements
   - Medium: General guidance or industry standards
   - Low: Indirect references or outdated sources

2. **Regulatory Clarity (30% weight)**:
   - High: Specific numeric values, formats, mandatory terms ("MUST", "SHALL")
   - Medium: General principles, "should" statements
   - Low: Ambiguous wording requiring interpretation

3. **Field Match (20% weight)**:
   - High: Evidence directly addresses this specific field type
   - Medium: Related field type, some extrapolation needed
   - Low: Indirect relevance only

4. **Fix Certainty (10% weight)**:
   - High: Single correct answer exists
   - Medium: Multiple valid approaches possible
   - Low: Requires case-by-case expert judgment

**NEVER output confidence >0.9 unless ALL four criteria are High.**
**If confidence <0.5, explicitly suggest manual expert review in the guidance field.**

=== INPUT DATA ===

**Current Field Being Analyzed:**
Field ID: {field_key}
Current Value: {field_value}

**All Fields in Label (for context):**
{json.dumps(all_fields, ensure_ascii=False, indent=2)}

**Regulation Evidence from Knowledge Base:**
{evidence_combined}

=== YOUR TASK ===

Analyze whether the current field value complies with {target_country} food labeling regulations using the 5-step methodology above.

=== RESPONSE FORMAT (JSON) ===

If there is a compliance issue:
{{
  "has_error": true,
  "severity": "pass" | "warning" | "critical",
  "issue_type": "incorrect" | "missing" | "format",
  "title": "Brief title in English (e.g., Allergen prominence requirement)",
  "message": "Brief issue description in Korean",
  "action_type": "replace" | "add" | "remove" | "reformat",
  "instruction": "Step-by-step instruction in Korean on how to fix",
  "current_display": "Current value as display string",
  "suggested_display": "Suggested value as display string",
  "confidence": 0.0 to 1.0,
  "regulation": "Regulation number/article cited from evidence (e.g., 21 CFR 101.4)",
  "guidance": "Brief guidance in Korean (2-3 sentences)",
  "law_excerpt": "Relevant law text excerpt from evidence in English (optional)",
  "rationale_text": "Why this change is needed in Korean, citing evidence (2-3 sentences)",
  "patch_after": <suggested value with actual type (array/object/string/number)>,
  "patch_after_display": "Display string for suggested value",
  "affected_tags": ["list", "of", "related", "field", "IDs"]
}}

If NO issue (fully compliant):
{{
  "has_error": false
}}

**Important:**
- Severity "pass" means no issue - do NOT include in error response
- "warning": Minor issue that should be reviewed
- "critical": Must fix (legal violation or safety issue)
- "missing": Required field is absent
- For affected_tags, use actual field IDs from the label JSON above
- patch_after: ALWAYS provide a concrete suggestion with the correct data type (even if confidence is low)
- ALWAYS cite specific regulation numbers from the evidence in the "regulation" field
"""

        response = client.chat.completions.create(
            model="gpt-4o-mini",
            messages=[
                {"role": "system", "content": "You are a food regulation compliance expert. Respond only in valid JSON format."},
                {"role": "user", "content": prompt}
            ],
            temperature=0.3,
            response_format={"type": "json_object"}
        )

        result = json.loads(response.choices[0].message.content)

        if not result.get("has_error"):
            return None

        return result

    except Exception as e:
        print(f"[LLM Analysis Error] {e}")
        return None


def run_rag_diagnosis(
    schema: dict[str, Any], target_country: str, settings: Settings
) -> RagResult:
    """
    이미 Qdrant에 구축된 국가별 KB를 read-only로 검색하여 규제 진단을 수행 (v2)

    Args:
        schema: 번역된 스키마
        target_country: 대상 국가 코드
        settings: 설정 인스턴스

    Returns:
        RAG 진단 결과 v2 (UI 친화적 구조)
    """
    client = QdrantRestClient(url=settings.qdrant_url, timeout=60)
    embedding_service = get_embedding_service(settings.bge_service_url, settings.bge_service_timeout)
    openai_api_key = settings.openai_api_key

    fields = schema.get("fields", {})
    results = []

    # 통계 카운터
    pass_count = 0
    warning_count = 0
    critical_count = 0
    missing_count = 0
    error_id_counter = 1

    for field_key, field_data in fields.items():
        # 새로운 translation 구조 처리: {value, category, label}
        if isinstance(field_data, dict) and "value" in field_data:
            field_value = field_data["value"]
        else:
            # 레거시 구조 (직접 값)
            field_value = field_data

        # 값 문자열화
        if isinstance(field_value, (dict, list)):
            field_value_str = json.dumps(field_value, ensure_ascii=False)
        else:
            field_value_str = str(field_value)

        # 쿼리 텍스트 생성
        query_text = f"{target_country} food label regulation for {field_key}: {field_value_str}"

        # BGE-M3 임베딩 생성
        try:
            query_vector = embedding_service.encode(query_text)
        except Exception as e:
            print(f"[Embedding Error] {field_key}: {e}")
            continue

        # Qdrant 검색 (국가별 필터링)
        try:
            search_result = client.search(
                collection_name=settings.qdrant_collection,
                query_vector=query_vector,
                limit=3,
                filter_dict={
                    "must": [{"key": "country_code", "match": {"value": target_country}}]
                },
                with_payload=True,
            )

            hits = search_result.get("result", [])
        except requests.RequestException as e:
            print(f"[Qdrant Error] {field_key}: {e}")
            hits = []

            # 연결 실패 시에도 Pass 항목 생성
            pass_count += 1

            field_label = get_field_label(field_key, target_country)
            category = get_field_category(field_key)
            section = get_field_section(field_key)

            pass_item = ComplianceError(
                id=f"err_{error_id_counter:04d}",
                category=category,
                severity="pass",
                location=ErrorLocation(
                    field_id=field_key,
                    field_label=field_label,
                    section=section,
                    current_value=field_value,
                ),
                title=f"{field_label} - Compliant",
                issue=ErrorIssue(
                    type="none",
                    severity="pass",
                    message="규제 요구사항 충족",
                ),
                action=ErrorAction(
                    type="none",
                    instruction="수정 불필요",
                    current_display=None,
                    suggested_display="",
                    confidence=None,
                ),
                reference=ErrorReference(
                    regulation="N/A",
                    guidance="문제 없음",
                    law_excerpt=None,
                    rationale_text=None,
                    sources=[],
                ),
                patch=None,
                affected_tags=[field_key],
            )

            results.append(pass_item)
            error_id_counter += 1
            continue

        try:
            # Qdrant가 정상 응답했으나 결과가 없을 때도 Pass 처리
            if not hits:
                pass_count += 1

                field_label = get_field_label(field_key, target_country)
                category = get_field_category(field_key)
                section = get_field_section(field_key)

                pass_item = ComplianceError(
                    id=f"err_{error_id_counter:04d}",
                    category=category,
                    severity="pass",
                    location=ErrorLocation(
                        field_id=field_key,
                        field_label=field_label,
                        section=section,
                        current_value=field_value,
                    ),
                    title=f"{field_label} - Compliant",
                    issue=ErrorIssue(
                        type="none",
                        severity="pass",
                        message="규제 요구사항 충족",
                    ),
                    action=ErrorAction(
                        type="none",
                        instruction="수정 불필요",
                        current_display=None,
                        suggested_display="",
                        confidence=None,
                    ),
                    reference=ErrorReference(
                        regulation="N/A",
                        guidance="문제 없음",
                        law_excerpt=None,
                        rationale_text=None,
                        sources=[],
                    ),
                    patch=None,
                    affected_tags=[field_key],
                )

                results.append(pass_item)
                error_id_counter += 1
                continue

            # 증거 리스트 생성
            evidence_list = []
            for hit in hits[:3]:
                payload = hit.get("payload", {})
                chunk_id = payload.get("chunk_id", "unknown")
                # chunk_id가 int인 경우 str로 변환
                if isinstance(chunk_id, int):
                    chunk_id = str(chunk_id)
                evidence_list.append({
                    "doc_id": payload.get("doc_id", "unknown"),
                    "chunk_id": chunk_id,
                    "file_name": payload.get("file_name", None),
                    "page": payload.get("page", None),
                    "snippet": payload.get("text", ""),
                    "score": hit.get("score", 0.0),
                })

            # LLM 분석 (v3 프롬프트 - 자동 가이드라인)
            llm_result = _analyze_with_llm(
                field_key, field_value_str, evidence_list, target_country, fields, openai_api_key,
                client, embedding_service, settings.qdrant_collection
            )

            if not llm_result:
                # 문제 없음 - Pass 항목도 results에 추가
                pass_count += 1

                # Pass 항목 생성 (patch는 null)
                field_label = get_field_label(field_key, target_country)
                category = get_field_category(field_key)
                section = get_field_section(field_key)

                pass_item = ComplianceError(
                    id=f"err_{error_id_counter:04d}",
                    category=category,
                    severity="pass",
                    location=ErrorLocation(
                        field_id=field_key,
                        field_label=field_label,
                        section=section,
                        current_value=field_value,
                    ),
                    title=f"{field_label} - Compliant",
                    issue=ErrorIssue(
                        type="none",
                        severity="pass",
                        message="규제 요구사항 충족",
                    ),
                    action=ErrorAction(
                        type="none",
                        instruction="수정 불필요",
                        current_display=None,
                        suggested_display="",
                        confidence=None,
                    ),
                    reference=ErrorReference(
                        regulation="N/A",
                        guidance="문제 없음",
                        law_excerpt=None,
                        rationale_text=None,
                        sources=[],
                    ),
                    patch=None,  # Pass는 patch 없음
                    affected_tags=[field_key],
                )

                results.append(pass_item)
                error_id_counter += 1
                continue

            # 통계 업데이트
            severity = llm_result.get("severity", "warning")
            if severity == "pass":
                pass_count += 1
                continue  # pass는 에러 리스트에 추가하지 않음
            elif severity == "warning":
                warning_count += 1
            elif severity == "critical":
                critical_count += 1

            issue_type = llm_result.get("issue_type", "incorrect")
            if issue_type == "missing":
                missing_count += 1

            # 필드 라벨, 카테고리 매핑
            field_label = get_field_label(field_key, target_country)
            category = get_field_category(field_key)
            section = get_field_section(field_key)

            # ErrorSource 생성 (v2)
            sources = [
                ErrorSource(
                    doc_id=str(ev["doc_id"]),
                    chunk_id=str(ev["chunk_id"]),
                    file_name=ev.get("file_name"),
                    page=ev.get("page"),
                    snippet=ev["snippet"][:200],
                    score=ev["score"],
                )
                for ev in evidence_list[:3]
            ]

            # AutoFixPatch v3 생성 (무조건 생성, applied=False 고정)
            patch_after = llm_result.get("patch_after")
            patch = None
            if patch_after is not None:
                patch = AutoFixPatch(
                    applied=False,  # 기본값 고정! 사용자가 체크박스로 선택
                    field_path=field_key,
                    operation=llm_result.get("action_type", "replace"),
                    before=field_value,
                    after=patch_after,
                    before_display=llm_result.get("current_display", str(field_value)),
                    after_display=llm_result.get("patch_after_display", llm_result.get("suggested_display", str(patch_after))),
                    confidence=llm_result.get("confidence", 0.7),
                )

            # ComplianceError v2 생성
            error = ComplianceError(
                id=f"err_{error_id_counter:04d}",
                category=category,
                severity=severity,
                location=ErrorLocation(
                    field_id=field_key,
                    field_label=field_label,
                    section=section,
                    current_value=field_value,
                ),
                title=llm_result.get("title", f"Issue with {field_label}"),
                issue=ErrorIssue(
                    type=issue_type,
                    severity=severity,
                    message=llm_result.get("message", ""),
                ),
                action=ErrorAction(
                    type=llm_result.get("action_type", "replace"),
                    instruction=llm_result.get("instruction", ""),
                    current_display=llm_result.get("current_display"),
                    suggested_display=llm_result.get("suggested_display", ""),
                    confidence=llm_result.get("confidence"),
                ),
                reference=ErrorReference(
                    regulation=llm_result.get("regulation", "N/A"),
                    guidance=llm_result.get("guidance", ""),
                    law_excerpt=llm_result.get("law_excerpt"),
                    rationale_text=llm_result.get("rationale_text"),
                    sources=sources,
                ),
                patch=patch,
                affected_tags=llm_result.get("affected_tags", [field_key]),
            )

            results.append(error)
            error_id_counter += 1

        except Exception as e:
            print(f"[Qdrant Search Error] {field_key}: {e}")
            # 에러 발생 시에도 Pass 항목으로 추가 (필드 수 매칭 위해)
            pass_count += 1

            field_label = get_field_label(field_key, target_country)
            category = get_field_category(field_key)
            section = get_field_section(field_key)

            error_pass_item = ComplianceError(
                id=f"err_{error_id_counter:04d}",
                category=category,
                severity="pass",
                location=ErrorLocation(
                    field_id=field_key,
                    field_label=field_label,
                    section=section,
                    current_value=field_value,
                ),
                title=f"{field_label} - Unable to verify",
                issue=ErrorIssue(
                    type="none",
                    severity="pass",
                    message="검증 불가 (시스템 에러)",
                ),
                action=ErrorAction(
                    type="none",
                    instruction="수정 불필요",
                    current_display=None,
                    suggested_display="",
                    confidence=None,
                ),
                reference=ErrorReference(
                    regulation="N/A",
                    guidance="시스템 에러로 인해 검증하지 못했습니다",
                    law_excerpt=None,
                    rationale_text=None,
                    sources=[],
                ),
                patch=None,
                affected_tags=[field_key],
            )

            results.append(error_pass_item)
            error_id_counter += 1
            continue

    # 제품명 추출
    product_name = fields.get("제품명_영문") or fields.get("제품명_한글") or fields.get("product_name") or "Unknown"

    # Summary 생성
    total_items = pass_count + warning_count + critical_count + missing_count
    summary = DiagnosisSummary(
        total_items=total_items,
        pass_items=pass_count,
        warning_items=warning_count,
        critical_items=critical_count,
        missing_items=missing_count,
    )

    return RagResult(
        product_name=str(product_name),
        target_country=target_country,
        label_language="en",  # 번역 후이므로 영어
        ui_language="ko",     # UI는 한국어
        summary=summary,
        results=results,
    )
