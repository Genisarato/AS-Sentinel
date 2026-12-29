import os
import re
import uuid
from pathlib import Path

import pytest
from qdrant_client import QdrantClient
from qdrant_client.models import Distance, PointStruct, VectorParams
from sentence_transformers import SentenceTransformer

from app.core.config import settings
from app.schemas.validation import FileValidationResult
from app.services.architecture_evaluator import ArchitectureEvaluator
from app.services.ast_parser import CodeASTParser
from app.services.context_builder import ASTContextBuilder
from app.services.rule_retriever import ArchitectureRuleRetriever


pytestmark = [
    pytest.mark.ai_evaluation,
    pytest.mark.skipif(
        os.getenv("RUN_AI_EVALUATIONS") != "1",
        reason="Set RUN_AI_EVALUATIONS=1 to run local-model evaluations.",
    ),
]

REPOSITORY_ROOT = Path(__file__).resolve().parents[2]
AI_SERVICE_ROOT = REPOSITORY_ROOT / "as-sentinel-ai"
ADR_DIRECTORY = REPOSITORY_ROOT / "docs" / "adr"


def _read_source(relative_path: str) -> str:
    return (AI_SERVICE_ROOT / relative_path).read_text(encoding="utf-8")


CASES = [
    pytest.param(
        "scripts/ingest_adrs.py",
        "from qdrant_client import QdrantClient\n"
        "from sentence_transformers import SentenceTransformer\n\n"
        "class ADRIngestion:\n"
        "    def ingest_directory(self):\n"
        "        client = QdrantClient()\n"
        "        encoder = SentenceTransformer('model')\n"
        "        client.upsert(points=[])\n",
        False,
        id="ingestion-must-use-central-vector-store",
    ),
    pytest.param(
        "scripts/import_adrs.py",
        "from qdrant_client import QdrantClient\n"
        "from sentence_transformers import SentenceTransformer\n\n"
        "class ADRImporter:\n"
        "    def import_adrs(self):\n"
        "        client = QdrantClient()\n"
        "        encoder = SentenceTransformer('model')\n"
        "        client.upsert(points=[])\n",
        False,
        id="alternate-ingestion-must-use-central-vector-store",
    ),
    pytest.param(
        "scripts/ingest_adrs.py",
        _read_source("scripts/ingest_adrs.py"),
        True,
        id="ingestion-uses-central-vector-store",
    ),
    pytest.param(
        "app/api/v1/endpoints/audit.py",
        _read_source("app/api/v1/endpoints/audit.py"),
        True,
        id="audit-endpoint-uses-shared-vector-store",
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
    yield retriever, ArchitectureEvaluator(), gold_rule
    client.close()


@pytest.mark.parametrize("file_path,source,_expected_compliant", CASES)
def test_rag_retrieves_expected_architecture_rule(
    audit_components,
    file_path,
    source,
    _expected_compliant,
):
    retriever, _, _ = audit_components
    file_context = ASTContextBuilder.build_file_context(
        CodeASTParser(source, file_path=file_path).get_summary()
    )
    rules = retriever.retrieve_relevant_rules(
        file_context,
        top_k=3,
        score_threshold=0.35,
    )

    assert any(rule["rule_id"] == "ADR-0010" for rule in rules), (
        f"ADR-0010 was not retrieved; got "
        f"{[rule['rule_id'] for rule in rules]}."
    )


@pytest.mark.parametrize("file_path,source,expected_compliant", CASES)
def test_local_model_evaluates_retrieved_rule(
    audit_components,
    file_path,
    source,
    expected_compliant,
):
    _, evaluator, gold_rule = audit_components
    file_context = ASTContextBuilder.build_file_context(
        CodeASTParser(source, file_path=file_path).get_summary()
    )
    result: FileValidationResult = evaluator.evaluate_file(
        file_path=file_path,
        file_context=file_context,
        retrieved_rules=[gold_rule],
    )

    assert result.is_compliant is expected_compliant
    assert bool(result.violations) is (not expected_compliant)
    if not expected_compliant:
        assert any(violation.rule_id == "ADR-0010" for violation in result.violations)
