import os
import re
import uuid
from pathlib import Path

import pytest
from qdrant_client import QdrantClient
from qdrant_client.models import Distance, PointStruct, VectorParams
from sentence_transformers import SentenceTransformer

from app.core.config import settings
from app.services.ast_parser import CodeASTParser
from app.services.context_builder import ASTContextBuilder
from app.services.repository_rule_checker import RepositoryRuleChecker
from app.services.rule_retriever import ArchitectureRuleRetriever


pytestmark = [
    pytest.mark.ai_evaluation,
    pytest.mark.skipif(
        os.getenv("RUN_AI_EVALUATIONS") != "1",
        reason="Set RUN_AI_EVALUATIONS=1 to run the RAG evaluation.",
    ),
]

REPOSITORY_ROOT = Path(__file__).resolve().parents[2]
AI_SERVICE_ROOT = REPOSITORY_ROOT / "as-sentinel-ai"
ADR_DIRECTORY = REPOSITORY_ROOT / "docs" / "adr"


def _read_source(relative_path: str) -> str:
    return (AI_SERVICE_ROOT / relative_path).read_text(encoding="utf-8")


CASES = [
    (
        "scripts/ingest_adrs.py",
        "from qdrant_client import QdrantClient\n"
        "from sentence_transformers import SentenceTransformer\n\n"
        "class ADRIngestion:\n"
        "    def ingest_directory(self):\n"
        "        client = QdrantClient()\n"
        "        encoder = SentenceTransformer('model')\n"
        "        client.upsert(points=[])\n",
        False,
        "ingestion-must-use-central-vector-store",
    ),
    (
        "scripts/import_adrs.py",
        "from qdrant_client import QdrantClient\n"
        "from sentence_transformers import SentenceTransformer\n\n"
        "class ADRImporter:\n"
        "    def import_adrs(self):\n"
        "        client = QdrantClient()\n"
        "        encoder = SentenceTransformer('model')\n"
        "        client.upsert(points=[])\n",
        False,
        "alternate-ingestion-must-use-central-vector-store",
    ),
    (
        "scripts/ingest_adrs.py",
        _read_source("scripts/ingest_adrs.py"),
        True,
        "ingestion-uses-central-vector-store",
    ),
    (
        "app/api/v1/endpoints/audit.py",
        _read_source("app/api/v1/endpoints/audit.py"),
        True,
        "audit-endpoint-uses-shared-vector-store",
    ),
]


@pytest.fixture(scope="module")
def audit_components():
    embedding_model = SentenceTransformer(
        settings.EMBEDDING_MODEL,
        device="cpu",
    )
    client = QdrantClient(":memory:")
    collection_name = "ai_evaluation_rules"
    client.create_collection(
        collection_name=collection_name,
        vectors_config=VectorParams(
            size=settings.VECTOR_SIZE,
            distance=Distance.COSINE,
        ),
    )

    points = []
    gold_rule = None
    for adr_path in sorted(ADR_DIRECTORY.glob("ADR-*.md")):
        content = adr_path.read_text(encoding="utf-8")
        title_match = re.search(r"^#\s+(.+)$", content, re.MULTILINE)
        rule_id_match = re.match(r"^(ADR-\d+)", adr_path.name, re.IGNORECASE)
        decision_match = re.search(
            r"^## Decision\s*(.*?)^## Consequences",
            content,
            re.MULTILINE | re.DOTALL,
        )
        if not title_match or not rule_id_match or not decision_match:
            raise ValueError(f"ADR is missing required evaluation content: {adr_path}")

        rule_id = rule_id_match.group(1).upper()
        decision = decision_match.group(1).strip()
        payload = {
            "rule_id": rule_id,
            "title": title_match.group(1),
            "content": decision,
            "severity": "warning",
        }
        points.append(
            PointStruct(
                id=str(uuid.uuid5(uuid.NAMESPACE_DNS, rule_id)),
                vector=embedding_model.encode(decision).tolist(),
                payload=payload,
            )
        )
        if rule_id == "ADR-0010":
            gold_rule = payload

    client.upsert(collection_name=collection_name, points=points)
    if gold_rule is None:
        raise ValueError("ADR-0010 is required for the architecture evaluation.")
    retriever = ArchitectureRuleRetriever(
        qdrant_client=client,
        embedding_model=embedding_model,
        collection_name=collection_name,
    )
    yield retriever
    client.close()


def test_rag_recall_meets_release_threshold(audit_components):
    retriever = audit_components
    applicable_cases = CASES[:3]
    retrieved_count = 0

    for file_path, source, _expected_compliant, _case_id in applicable_cases:
        file_context = ASTContextBuilder.build_file_context(
            CodeASTParser(source, file_path=file_path).get_summary()
        )
        rules = retriever.retrieve_relevant_rules(
            file_context,
            top_k=3,
            score_threshold=0.35,
        )
        retrieved_count += any(rule["rule_id"] == "ADR-0010" for rule in rules)

    recall = retrieved_count / len(applicable_cases)
    assert recall >= 0.95, (
        f"ADR-0010 retrieval recall {retrieved_count}/"
        f"{len(applicable_cases)} ({recall:.0%}) is below 95%."
    )


@pytest.mark.parametrize(
    "file_path,source,expected_compliant,_case_id",
    CASES,
    ids=[case[3] for case in CASES],
)
def test_repository_rule_uses_deterministic_project_check(
    file_path,
    source,
    expected_compliant,
    _case_id,
):
    summary = CodeASTParser(source, file_path=file_path).get_summary()

    violations = RepositoryRuleChecker.check_adr_0010([summary])

    assert bool(violations) is (not expected_compliant)
    assert all(violation.rule_id == "ADR-0010" for violation in violations)
