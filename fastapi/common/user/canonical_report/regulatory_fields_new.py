from __future__ import annotations

import json
from typing import Any, Dict, List, Optional, Tuple, Union

from openai import OpenAI
from diagnosis_api.services.qdrant_client import QdrantRestClient
from diagnosis_api.services.embeddings import EmbeddingService

"""
Country-specific regulatory field selector.

Given a canonical output payload and a country code, this module uses an LLM
to pick only the fields that are required for that country's food label.
REFACTORED: Returns a LIST of required fields (Original API Format),
with fields FLATTENED to strings (no nested dicts).
NO FALLBACK: Returns error if LLM is unavailable or fails.
"""


def _preview_value(value: Any, max_len: int = 1500) -> str:
    """Stringify and truncate values for prompt context."""
    if value is None:
        return "null"
    try:
        if isinstance(value, list):
            # Special handling for Ingredient List to highlight allergens
            # If items are dicts and have '알레르기유발물질' or 'allergen', pull it out
            is_ingredient_list = value and isinstance(value[0], dict) and any('원료' in str(k) or 'ingredient' in str(k).lower() for k in value[0].keys())
            
            if is_ingredient_list:
                items_str = []
                extracted_allergens = []
                for item in value:
                    name = item.get('원료명_국문') or item.get('원료명_영문') or 'Unknown'
                    allergen = item.get('알레르기유발물질') or item.get('allergen')
                    if allergen and allergen not in ["null", "None", "없음"]:
                        extracted_allergens.append(f"{name}({allergen})")
                        items_str.append(f"{name} [Allergen: {allergen}]")
                    else:
                        items_str.append(str(name))
                
                # Pre-pend extracted allergens to make sure LLM sees them
                summary = ", ".join(items_str)
                if extracted_allergens:
                    summary = f"*** DETECTED ALLERGENS: {', '.join(extracted_allergens)} *** | Ingredients: " + summary
                
                text = summary
            else:
                text = json.dumps(value, ensure_ascii=False)
        elif isinstance(value, dict):
            text = json.dumps(value, ensure_ascii=False)
        else:
            text = str(value)
    except Exception:
        text = str(value)
    return text if len(text) <= max_len else text[:max_len] + "…"


def _flatten_to_string(value: Any) -> str:
    """
    Recursively flatten complex objects into a single readable string for label display.
    e.g., {"fat": "10g", "sugar": "5g"} -> "fat: 10g, sugar: 5g"
    """
    if value is None:
        return ""
    if isinstance(value, (str, int, float, bool)):
        return str(value)
    
    if isinstance(value, list):
        # List of simple items
        if all(isinstance(x, (str, int, float, bool)) for x in value):
            return ", ".join(map(str, value))
        # List of dicts or mixed
        return " / ".join(_flatten_to_string(x) for x in value if x)
    
    if isinstance(value, dict):
        # Dict -> "key: value, key2: value2"
        parts = []
        for k, v in value.items():
            # Skip empty values but keep 0 or False
            if v in (None, ""):
                continue
            if isinstance(v, (list, dict)) and not v:
                continue
            parts.append(f"{k}: {_flatten_to_string(v)}")
        return ", ".join(parts)
    
    return str(value)


def build_field_inventory(fields: Dict[str, Any], field_tags: Dict[str, Any], max_len: int = 280) -> List[Dict[str, Any]]:
    """
    Build a rich inventory with values and tags to help LLM decide relevance.
    Flattens nested dictionaries into dot-notation paths for LLM clarity.
    """
    inventory: List[Dict[str, Any]] = []
    
    def _get_tags(root_key: str, sub_key: str = None) -> List[str]:
        # 1. Look for root tags
        root_tags = []
        if root_key in field_tags:
            val = field_tags[root_key]
            if isinstance(val, list):
                root_tags = val
            elif isinstance(val, dict) and sub_key:
                # Row-level tags matching sub_key
                if sub_key in val:
                    root_tags = val[sub_key]
        return root_tags

    def _add_entry(path: str, val: Any, tags: List[str]):
        if val in (None, "", [], {}):
            return
        inventory.append({
            "path": path,  # This will be the dot-notation path
            "preview": _preview_value(val, max_len),
            "tags": tags
        })

    for key, val in fields.items():
        # Get tags for the top-level key
        top_tags = _get_tags(key)
        
        # Always add the key itself first
        _add_entry(key, val, top_tags)

        # If value is a Dict (e.g. "제품기본정보"), ALSO expand its children for detail
        if isinstance(val, dict):
            for sub_k, sub_v in val.items():
                full_path = f"{key}.{sub_k}"
                # Inherit tags from parent
                _add_entry(full_path, sub_v, top_tags)

    return inventory


def _extract_payload_sections(payload: Dict[str, Any]) -> Tuple[Dict[str, Any], Dict[str, Any], Dict[str, Any]]:
    """Extract fields, tags, provenance from various payload shapes."""
    canonical_section = payload.get("canonical") if isinstance(payload, dict) else None
    
    if canonical_section and isinstance(canonical_section, dict):
        fields = canonical_section.get("fields", {}) or {}
        provenance = canonical_section.get("provenance", {}) or {}
    else:
        fields = payload.get("fields", {}) if isinstance(payload, dict) else {}
        provenance = payload.get("provenance", {}) if isinstance(payload, dict) else {}

    field_tags = payload.get("field_tags", {}) if isinstance(payload, dict) else {}
    if not field_tags and canonical_section and isinstance(canonical_section, dict):
        field_tags = canonical_section.get("field_tags", {}) or {}
        
    return fields, field_tags, provenance


def _build_rag_queries(country_code: str, inventory: List[Dict[str, Any]]) -> List[str]:
    # Look for product name in inventory paths
    prod_candidates = [
        item["preview"] for item in inventory 
        if "제품명" in item["path"] or "product_name" in item["path"].lower()
    ]
    prod_context = prod_candidates[0] if prod_candidates else "food product"
    country_code = country_code.upper()
    return [
        f"{country_code} food label mandatory requirements for {prod_context}",
        f"{country_code} packaged food labeling ingredient allergen nutrition rules",
    ]


def _retrieve_regulations(
    country_code: str,
    inventory: List[Dict[str, Any]],
    qdrant_client: Optional[QdrantRestClient],
    embedding_service: Optional[EmbeddingService],
    collection_name: Optional[str],
) -> List[Dict[str, Any]]:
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
                limit=3,
                filter_dict={"must": [{"key": "country_code", "match": {"value": country_code.upper()}}]},
                with_payload=True,
            )
        except Exception:
            continue

        hits = search_result.get("result", [])
        for hit in hits:
            payload = hit.get("payload", {})
            text = payload.get("text") or payload.get("chunk") or ""
            if not text:
                continue
            snippets.append({
                "text": text[:600],
                "source": payload.get("file_name") or "RegDB"
            })

    seen = set()
    uniq = []
    for s in snippets:
        if s["text"] not in seen:
            seen.add(s["text"])
            uniq.append(s)
    return uniq[:6]


def _format_evidence(snippets: List[Dict[str, Any]]) -> str:
    if not snippets:
        return "(No specific regulations found in KB. Apply general international standards.)"
    lines = []
    for i, s in enumerate(snippets, 1):
        lines.append(f"Reg[{i}]: {s['text']} (Source: {s['source']})")
    return "\n".join(lines)


def _llm_generate_label_content(
    country_code: str,
    inventory: List[Dict[str, Any]],
    evidence: str,
    client: OpenAI,
    model: str,
) -> Union[List[Dict[str, Any]], str]:
    """
    Asks LLM to generate a FLAT list of label elements.
    Returns List[Dict] on success, or Error Message (str) on failure.
    """
    
    prompt = (
        f"You are a Regulatory Affairs Specialist for Food Labeling in {country_code}.\n"
        "Your task is to review the available product data and create the **Final Content** "
        "to be printed on the consumer packaging label.\n\n"
        
        "**CRITICAL INSTRUCTIONS:**\n"
        "1. **FLAT STRUCTURE**: Output a simple list. Do NOT return nested objects (dictionaries/lists) as values.\n"
        "2. **RELEVANCE**: Only include fields legally required or standard for consumer labels. **MUST INCLUDE**: Ingredient List (원재료명, 배합표), Allergens (알레르기), Nutrition Facts, Product Name, Dates, Net Weight.\n"
        "3. **GROUPING & TRANSFORMATION**: \n"
        "   - **Prefer High-Level Keys**: For complex sections like Nutrition Facts or Ingredient List, use the **PARENT KEY** (e.g., '영양성분_분석결과') and combine all child values into a single string.\n"
        "   - **COMPLETENESS**: When flattening lists (especially Ingredients), **INCLUDE ALL ITEMS VERBATIM**. Do NOT summarize, truncate, calculate, or merge percentages.\n"
        "   - **INGREDIENT NAMES**: Use the EXACT value from **'원료명_국문'** (Korean Name). Do NOT use English names, 'Function' (기능), or translate/paraphrase. (e.g., '레몬농축액' -> Keep '레몬농축액', NOT '레몬주스').\n"
        "   - **ALLERGENS (CRITICAL)**: \n"
        "     - **Single Entry**: You MUST provide allergen information as a single item with the key **'알레르기정보'** (or '알레르기유발물질'). Do NOT create multiple entries for allergens.\n"
        "     - **Deep Scan & Aggregation**: Look at the 'Preview' text for '원료목록'. If you see '*** DETECTED ALLERGENS ***' or any mention of allergens in the ingredient list items, collect ALL unique allergen names.\n"
        "     - **Format**: List the specific allergens found, separated by commas (e.g., '레몬, 땅콩'). If no allergens are found, output '없음'.\n"
        "   - **Format**: 'Key: Value, Key: Value' (e.g., '탄수화물: 8g, 당류: 7.8g'). Do NOT split them into separate label elements unless they appear separately on the label.\n"
        "4. **LANGUAGE & KEYS**: \n"
        "   - **DO NOT TRANSLATE VALUES**: Keep the `display_text` exactly in the original language (Korean).\n"
        "   - **USE EXACT PATHS**: Use the path from 'Available Product Data'.\n"
        "5. **TAG FILTERING**:\n"
        "   - The 'Available Product Data' provides `tags` for each item (often inherited from parent).\n"
        "   - **Refine the Tags**: Select ONLY the tags that specifically apply to the field you chose. (e.g., if parent has ['General', 'Origin'], 'Product Name' gets ['General'], 'Made in Korea' gets ['Origin']).\n\n"
        
        "**Available Product Data:**\n"
        f"{json.dumps(inventory, ensure_ascii=False, indent=2)}\n\n"
        
        "**Regulatory Context (Reference):**\n"
        f"{evidence}\n\n"
        
        "**Output Format (JSON Only):**\n"
        "{\n"
        "  \"label_elements\": [\n"
        "    {\n"
        "      \"original_path\": \"(The EXACT path from product data)\",\n"
        "      \"display_text\": \"(The flattened string value)\",\n"
        "      \"tags\": [\"(Selected subset of tags)\"],\n"
        "      \"reason\": \"(REQUIRED: Briefly explain why this field is necessary, citing specific regulation article/law name or referencing the provided 'Regulatory Context' evidence)\"\n"
        "    }\n"
        "  ]\n"
        "}"
    )

    try:
        resp = client.chat.completions.create(
            model=model,
            messages=[
                {"role": "system", "content": "You are a helpful regulatory assistant. Output strictly valid JSON."},
                {"role": "user", "content": prompt},
            ],
            temperature=0.1,
            response_format={"type": "json_object"},
        )
        raw = resp.choices[0].message.content
        data = json.loads(raw)
        return data.get("label_elements", [])
    except Exception as e:
        return f"LLM Generation Error: {str(e)}"


def _resolve_tags(path: str, field_tags: Dict[str, Any], default_tags: Optional[List[str]] = None) -> List[str]:
    default_tags = default_tags or []
    
    if path in field_tags:
        return _flatten_tags(field_tags[path])
    
    if "." in path:
        leaf = path.split(".")[-1]
        if leaf in field_tags:
            return _flatten_tags(field_tags[leaf])

    if "." in path:
        parts = path.split(".")
        for i in range(len(parts) - 1, 0, -1):
            sub_path = ".".join(parts[:i])
            if sub_path in field_tags:
                return _flatten_tags(field_tags[sub_path])
            
    return default_tags

def _flatten_tags(val: Any) -> List[str]:
    if isinstance(val, list):
        return val
    if isinstance(val, dict):
        unique = set()
        for v in val.values():
            if isinstance(v, list):
                unique.update(v)
        return sorted(list(unique))
    return []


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
    Main entry point.
    Returns the ORIGINAL API structure (List of fields), but with FLATTENED values and REFINED TAGS.
    """
    fields, field_tags, provenance = _extract_payload_sections(payload)
    
    if not fields:
        return {
            "country": country_code.upper(),
            "required_fields": [],
            "field_tags": {},
            "source": "error",
            "error": "No input fields provided"
        }

    if not use_llm or not client:
        return {
            "country": country_code.upper(),
            "required_fields": [],
            "field_tags": {},
            "source": "error",
            "error": "LLM disabled or Client not available. Fallback is disabled."
        }

    # 1. Prepare Inventory (Flattened Paths)
    # Reverted to simpler inventory build (no path_map) because logic was working before.
    inventory = build_field_inventory(fields, field_tags)
    
    # 2. Retrieve Regulations
    snippets = _retrieve_regulations(country_code, inventory, qdrant_client, embedding_service, collection_name)
    evidence = _format_evidence(snippets)

    # 3. Generate Content
    elements_or_error = _llm_generate_label_content(country_code, inventory, evidence, client, model)

    if isinstance(elements_or_error, str):
        return {
            "country": country_code.upper(),
            "required_fields": [],
            "field_tags": {},
            "source": "error",
            "error": elements_or_error
        }
    
    elements = elements_or_error
    if not elements:
         return {
            "country": country_code.upper(),
            "required_fields": [],
            "field_tags": {},
            "source": "error",
            "error": "LLM returned empty requirements list."
        }

    # Reconstruct Output in LIST format
    required_fields = []
    output_field_tags = {}

    for el in elements:
        original_path = el.get("original_path")
        # Display Key: Use the leaf part of the path
        display_key = original_path.split(".")[-1] if original_path else el.get("label_item", "Unknown")
        
        # [FIX] Force rename key for Allergens if LLM reused '원료목록' path
        reason_text = el.get("reason", "").lower()
        if "allergen" in reason_text or "알레르기" in reason_text:
            # If the key looks like an ingredient list but is actually allergen info
            if "원료" in display_key or "ingredient" in display_key.lower():
                display_key = "알레르기정보"

        text = el.get("display_text")
        if isinstance(text, (dict, list)):
            text = _flatten_to_string(text)
        
        reason = el.get("reason", "")
        
        # Tag Logic (Restored to exactly what worked before)
        final_tags = []
        if original_path:
            # Source of Truth: All tags from source (inherited via full path)
            source_tags = _resolve_tags(original_path, field_tags)
            
            # LLM Selected Tags
            llm_tags = el.get("tags", [])
            
            if llm_tags:
                validated_tags = [t for t in llm_tags if t in source_tags]
                final_tags = validated_tags if validated_tags else source_tags
            else:
                final_tags = source_tags
        
        required_fields.append({
            "path": display_key,
            "value": text,
            "tags": final_tags,
            "reason": reason
        })
        
        if final_tags:
            output_field_tags[display_key] = final_tags

    return {
        "country": country_code.upper(),
        "required_fields": required_fields,
        "field_tags": output_field_tags,
        "source": "llm"
    }
