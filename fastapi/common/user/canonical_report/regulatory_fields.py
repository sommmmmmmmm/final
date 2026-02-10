from __future__ import annotations

import json
from typing import Any, Dict, List, Optional, Tuple

from openai import OpenAI
from diagnosis_api.services.qdrant_client import QdrantRestClient
from diagnosis_api.services.embeddings import EmbeddingService

"""
Country-specific regulatory field selector.

Given a canonical output payload and a country code, this module uses an LLM
to pick only the fields that are likely required for that country's food label
or regulatory submission. The goal is to keep the response small and
front-end friendly even when the canonical payload contains many keys.
"""


def _preview_value(value: Any, max_len: int = 280) -> str:
    """Stringify and truncate values so prompts stay compact."""
    try:
        text = json.dumps(value, ensure_ascii=False)
    except Exception:
        text = str(value)
    return text if len(text) <= max_len else text[:max_len] + "…"


def build_field_inventory(fields: Dict[str, Any], max_len: int = 280) -> List[Dict[str, Any]]:
    """
    Build a lightweight inventory of available fields (path + preview) so the LLM
    can select from them without seeing the entire payload.
    """
    inventory: List[Dict[str, Any]] = []
    for key, val in fields.items():
        entry: Dict[str, Any] = {
            "path": key,
            "type": "list" if isinstance(val, list) else "object" if isinstance(val, dict) else type(val).__name__,
            "preview": _preview_value(val, max_len),
        }
        if isinstance(val, list):
            entry["length"] = len(val)
        if isinstance(val, dict):
            entry["keys"] = list(val.keys())[:8]
        inventory.append(entry)
    return inventory


def _extract_payload_sections(payload: Dict[str, Any]) -> Tuple[Dict[str, Any], Dict[str, Any], Dict[str, Any]]:
    """
    Accept either the full canonical response or just the canonical section.
    Returns (fields, field_tags, provenance).
    """
    canonical_section = payload.get("canonical") if isinstance(payload, dict) else None
    if canonical_section and isinstance(canonical_section, dict):
        fields = canonical_section.get("fields", {}) or {}
        provenance = canonical_section.get("provenance", {}) or {}
    else:
        fields = payload.get("fields", {}) if isinstance(payload, dict) else {}
        provenance = payload.get("provenance", {}) if isinstance(payload, dict) else {}
    if not provenance and isinstance(payload, dict):
        provenance = payload.get("provenance", {}) or {}

    field_tags = payload.get("field_tags", {}) if isinstance(payload, dict) else {}
    if not field_tags and canonical_section and isinstance(canonical_section, dict):
        field_tags = canonical_section.get("field_tags", {}) or {}
    return fields, field_tags, provenance


def _build_rag_queries(country_code: str, inventory: List[Dict[str, Any]], limit: int = 8) -> List[str]:
    field_names = [item.get("path") for item in inventory[:limit] if isinstance(item, dict)]
    names_str = ", ".join([fn for fn in field_names if isinstance(fn, str)])
    country_code = country_code.upper()
    return [
        f"{country_code} mandatory food label fields {names_str}",
        f"{country_code} packaged food labeling requirements ingredients allergens nutrition expiry",
        f"{country_code} consumer package label must include product name manufacturer address net quantity lot expiry allergens",
    ]


def _retrieve_regulations(
    country_code: str,
    inventory: List[Dict[str, Any]],
    qdrant_client: Optional[QdrantRestClient],
    embedding_service: Optional[EmbeddingService],
    collection_name: Optional[str],
    per_query_limit: int = 4,
) -> List[Dict[str, Any]]:
    """Fetch regulatory snippets from Qdrant for the country."""
    if not qdrant_client or not embedding_service or not collection_name:
        return []

    queries = _build_rag_queries(country_code, inventory)
    snippets: List[Dict[str, Any]] = []

    for query in queries:
        try:
            vector = embedding_service.encode(query)
            search_result = qdrant_client.search(
                collection_name=collection_name,
                query_vector=vector,
                limit=per_query_limit,
                filter_dict={"must": [{"key": "country_code", "match": {"value": country_code.upper()}}]},
                with_payload=True,
            )
        except Exception as e:
            print(f"[RegulatoryRAG] Qdrant search failed: {e}")
            continue

        hits = search_result.get("result", [])
        for hit in hits:
            payload = hit.get("payload", {}) if isinstance(hit, dict) else {}
            text = payload.get("text") or payload.get("chunk") or ""
            if not text:
                continue
            snippets.append(
                {
                    "score": hit.get("score"),
                    "text": text[:800],
                    "file_name": payload.get("file_name") or payload.get("doc_id"),
                    "page": payload.get("page"),
                }
            )

    # Deduplicate by text
    seen = set()
    uniq = []
    for snip in snippets:
        key = snip["text"]
        if key in seen:
            continue
        seen.add(key)
        uniq.append(snip)
    return uniq[:12]


def _lookup_value(fields: Dict[str, Any], path: str) -> Any:
    """Dot-notation lookup for nested objects."""
    current: Any = fields
    for part in path.split("."):
        if isinstance(current, dict) and part in current:
            current = current[part]
        else:
            return None
    return current


def _resolve_tags(path: str, field_tags: Dict[str, Any], default_tags: Optional[List[str]] = None) -> List[str]:
    """
    Best-effort tag lookup:
    - Exact path match
    - Top-level key match
    - If tags are a dict (row-level), flatten unique tag values
    """
    default_tags = default_tags or []
    if path in field_tags and isinstance(field_tags[path], list):
        return [t for i, t in enumerate(field_tags[path]) if isinstance(t, str) and t not in field_tags[path][:i]]

    root = path.split(".", 1)[0]
    tags = field_tags.get(root)
    if isinstance(tags, list):
        return [t for i, t in enumerate(tags) if isinstance(t, str) and t not in tags[:i]]
    if isinstance(tags, dict):
        flat: List[str] = []
        for _, row_tags in tags.items():
            if isinstance(row_tags, list):
                for tag in row_tags:
                    if isinstance(tag, str) and tag not in flat:
                        flat.append(tag)
        return flat or default_tags
    return default_tags


def _filter_field_tags(field_tags: Dict[str, Any], selected_paths: List[str]) -> Dict[str, Any]:
    """Keep only tags whose top-level key was selected."""
    roots = {p.split(".", 1)[0] for p in selected_paths}
    return {k: v for k, v in field_tags.items() if k in roots}


def _trim_field_tags(field_tags: Dict[str, Any], max_len: int = 180) -> Dict[str, Any]:
    """Trim nested tags for prompt brevity."""
    trimmed: Dict[str, Any] = {}
    for k, v in field_tags.items():
        if isinstance(v, list):
            trimmed[k] = v[:8]
        elif isinstance(v, dict):
            # Keep at most a couple of entries
            keys = list(v.keys())[:2]
            trimmed[k] = {kk: v[kk][:8] if isinstance(v[kk], list) else v[kk] for kk in keys}
        else:
            trimmed[k] = v
    # Truncate JSON string length if huge
    try:
        payload = json.dumps(trimmed, ensure_ascii=False)
        if len(payload) > max_len:
            return {}
    except Exception:
        return {}
    return trimmed


def _format_snippets(snippets: List[Dict[str, Any]]) -> str:
    lines = []
    for i, snip in enumerate(snippets[:6], 1):
        src = snip.get("file_name") or "source"
        page = f" p{snip.get('page')}" if snip.get("page") else ""
        score = snip.get("score")
        score_str = f"{score:.3f}" if isinstance(score, (int, float)) else ""
        lines.append(f"[{i}] ({score_str}) {src}{page}: {snip.get('text')}")
    return "\n".join(lines)


def _llm_select_fields(
    country_code: str,
    fields: Dict[str, Any],
    field_tags: Dict[str, Any],
    client: OpenAI,
    model: str,
    qdrant_client: Optional[QdrantRestClient],
    embedding_service: Optional[EmbeddingService],
    collection_name: Optional[str],
) -> Optional[List[Dict[str, Any]]]:
    inventory = build_field_inventory(fields)
    trimmed_tags = _trim_field_tags(field_tags)
    snippets = _retrieve_regulations(country_code, inventory, qdrant_client, embedding_service, collection_name)
    evidence = _format_snippets(snippets)

    prompt = (
        "You are a regulatory expert for packaged food labels.\n"
        f"Country code: {country_code}\n"
        "Select only the fields that are required or strongly recommended on a consumer-facing label "
        "and regulatory submissions for this country. Use the available field inventory, tags, and regulatory evidence as hints. "
        "Do NOT invent new field names. Prefer product identity, manufacturer/origin, net quantity, "
        "allergens, ingredient composition, nutrition, additives, lot/expiry/date, warnings, storage, and contact info.\n\n"
        "Regulatory evidence (from KB):\n"
        f"{evidence or '(no evidence, fall back to general rules)'}\n\n"
        "Available fields (path + preview):\n"
        f"{json.dumps(inventory, ensure_ascii=False, indent=2)}\n\n"
        "Field tags (hints):\n"
        f"{json.dumps(trimmed_tags, ensure_ascii=False, indent=2)}\n\n"
        "Return ONLY valid JSON in this shape:\n"
        '{\"required\": [{\"path\": \"<one of the available paths>\", \"reason\": \"short reason\", \"tags\": [\"tag1\", \"tag2\"]}]}\n'
        "Use at most 25 items. If unsure, include the safest mandatory labeling set."
    )

    resp = client.chat.completions.create(
        model=model,
        messages=[
            {"role": "system", "content": "You return only JSON and never invent field names."},
            {"role": "user", "content": prompt},
        ],
        temperature=0.2,
        max_tokens=800,
        response_format={"type": "json_object"},
    )
    raw = resp.choices[0].message.content if resp.choices else None
    if not raw:
        return None
    try:
        data = json.loads(raw)
    except Exception:
        return None
    required = data.get("required")
    return required if isinstance(required, list) else None


def select_regulatory_fields(
    country_code: str,
    payload: Dict[str, Any],
    client: Optional[OpenAI],
    model: str,
    use_llm: bool = True,
    qdrant_client: Optional[QdrantRestClient] = None,
    embedding_service: Optional[EmbeddingService] = None,
    collection_name: Optional[str] = None,
) -> Dict[str, Any]:
    """
    Main entry: select country-specific fields and return a compact payload.
    """
    fields, field_tags, provenance = _extract_payload_sections(payload)
    if not fields:
        return {
            "country": country_code.upper(),
            "required_fields": [],
            "field_tags": {},
            "source": "empty-input",
        }

    selections: Optional[List[Dict[str, Any]]] = None
    if use_llm and client:
        selections = _llm_select_fields(
            country_code,
            fields,
            field_tags,
            client,
            model,
            qdrant_client,
            embedding_service,
            collection_name,
        )

    # Fallback: include everything if LLM is not available
    if not selections:
        selections = [{"path": p, "reason": "fallback-include-all"} for p in fields.keys()]
        source = "fallback_all"
    else:
        source = "llm"

    normalized = []
    selected_paths: List[str] = []
    for item in selections:
        if not isinstance(item, dict):
            continue
        path = item.get("path")
        if not path or not isinstance(path, str):
            continue
        value = _lookup_value(fields, path)
        reason = item.get("reason") or ""
        tags = _resolve_tags(path, field_tags, default_tags=item.get("tags") if isinstance(item.get("tags"), list) else [])
        normalized.append(
            {
                "path": path,
                "value": value,
                "tags": tags,
                "reason": reason,
            }
        )
        selected_paths.append(path)

    filtered_tags = _filter_field_tags(field_tags, selected_paths)

    return {
        "country": country_code.upper(),
        "required_fields": normalized,
        "field_tags": filtered_tags,
        "provenance": {k: v for k, v in provenance.items() if k in {p.split('.', 1)[0] for p in selected_paths}},
        "source": source,
    }
