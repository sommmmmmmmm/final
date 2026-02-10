"""
Centralized environment/config loader for the unified Labelable FastAPI service.

All secrets and connection endpoints should be declared in .env at the project root
(user/.env). This module exposes a single Settings object for all subapps.
"""

from functools import lru_cache
from pathlib import Path

from dotenv import load_dotenv
from pydantic_settings import BaseSettings, SettingsConfigDict

BASE_DIR = Path(__file__).resolve().parent
load_dotenv(BASE_DIR / ".env", override=False)


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=BASE_DIR / ".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    # OpenAI
    openai_api_key: str = ""
    openai_llm_model: str = "gpt-4o-mini"
    llm_base_url: str = "https://api.openai.com/v1/chat/completions"
    enable_llm: bool = False

    # Qdrant
    qdrant_url: str = "http://localhost:6333"
    qdrant_collection: str = "food_law_docs"

    # BGE service
    bge_model_name: str = "BAAI/bge-m3"
    bge_service_url: str = ""
    bge_service_timeout: int = 30
    embedding_dim: int = 1024
    embedding_batch_size: int = 2
    embedding_max_input_chars: int = 2000

    # S3 for PDF uploads
    s3_bucket: str | None = None
    s3_prefix: str = ""
    s3_region: str | None = None
    s3_endpoint_url: str | None = None

    # AWS credentials (optional; boto3 also respects the standard env vars)
    aws_access_key_id: str | None = None
    aws_secret_access_key: str | None = None
    aws_session_token: str | None = None

    # Tavily (optional)
    tavily_api_key: str | None = None


@lru_cache
def get_settings() -> Settings:
    return Settings()
