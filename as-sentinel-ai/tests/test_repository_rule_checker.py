import re
from pathlib import Path

from app.services.ast_parser import CodeASTParser
from app.services.project_scanner import ProjectScanner
from app.services.repository_rule_checker import RepositoryRuleChecker


def _summary(file_path: str, source: str) -> dict[str, object]:
    return CodeASTParser(source, file_path=file_path).get_summary()


def test_adr_0010_flags_direct_construction_outside_central_store():
    summaries = [
        _summary(
            "app/vector_store/qdrant.py",
            "from qdrant_client import QdrantClient\n"
            "from sentence_transformers import SentenceTransformer\n"
            "client = QdrantClient()\n"
            "encoder = SentenceTransformer('model')\n",
        ),
        _summary(
            "app/api/audit.py",
            "from qdrant_client import QdrantClient as Client\n"
            "from sentence_transformers import SentenceTransformer as Encoder\n"
            "client = Client()\n"
            "encoder = Encoder('model')\n",
        ),
    ]

    violations = RepositoryRuleChecker.check_adr_0010(summaries)

    assert len(violations) == 2
    assert all(violation.rule_id == "ADR-0010" for violation in violations)
    assert any("QdrantClient" in violation.reason for violation in violations)
    assert any("SentenceTransformer" in violation.reason for violation in violations)


def test_adr_0010_allows_module_alias_and_shared_store_use():
    summaries = [
        _summary(
            "app/api/audit.py",
            "import qdrant_client as qc\n"
            "from app.vector_store.qdrant import vector_store\n"
            "client = vector_store.client\n"
            "factory = qc.QdrantClient\n",
        ),
    ]

    assert RepositoryRuleChecker.check_adr_0010(summaries) == []


def test_adr_0010_ignores_test_files_and_irrelevant_projects():
    summaries = [
        _summary(
            "tests/test_vector_store.py",
            "from qdrant_client import QdrantClient\n"
            "client = QdrantClient()\n",
        ),
        _summary("app/main.py", "def main():\n    return 'hello'\n"),
    ]

    assert RepositoryRuleChecker.check_adr_0010(summaries) == []


def test_adr_0010_accepts_the_current_ai_service_shared_store():
    service_root = Path(__file__).resolve().parents[1]
    summaries = ProjectScanner(str(service_root)).scan()

    assert RepositoryRuleChecker.check_adr_0010(summaries) == []


def test_adr_0010_quality_metrics_meet_release_thresholds():
    cases = [
        (
            _summary(
                "app/api/client.py",
                "from qdrant_client import QdrantClient\n"
                "client = QdrantClient()\n",
            ),
            True,
        ),
        (
            _summary(
                "app/api/embedder.py",
                "from sentence_transformers import SentenceTransformer as Encoder\n"
                "encoder = Encoder('model')\n",
            ),
            True,
        ),
        (
            _summary(
                "app/vector_store/qdrant.py",
                "from qdrant_client import QdrantClient\n"
                "client = QdrantClient()\n",
            ),
            False,
        ),
        (
            _summary(
                "app/api/shared.py",
                "from app.vector_store.qdrant import vector_store\n"
                "client = vector_store.client\n",
            ),
            False,
        ),
        (
            _summary(
                "tests/test_client.py",
                "from qdrant_client import QdrantClient\n"
                "client = QdrantClient()\n",
            ),
            False,
        ),
        (_summary("app/main.py", "def main():\n    return 1\n"), False),
    ]

    true_positives = 0
    false_positives = 0
    false_negatives = 0
    true_negatives = 0

    for summary, expected_violation in cases:
        violations = RepositoryRuleChecker.check_adr_0010([summary])
        detected_violation = bool(violations)

        if expected_violation and detected_violation:
            true_positives += 1
        elif expected_violation:
            false_negatives += 1
        elif detected_violation:
            false_positives += 1
        else:
            true_negatives += 1

        for violation in violations:
            assert violation.rule_id == "ADR-0010"
            assert re.match(
                rf"^{re.escape(summary['file_path'])}:\d+ constructs ",
                violation.reason,
            )

    precision = true_positives / (true_positives + false_positives)
    recall = true_positives / (true_positives + false_negatives)
    false_positive_rate = false_positives / (false_positives + true_negatives)

    assert precision >= 0.95, f"Precision {precision:.0%} is below 95%."
    assert recall >= 0.95, f"Recall {recall:.0%} is below 95%."
    assert false_positive_rate <= 0.05, (
        f"False-positive rate {false_positive_rate:.0%} exceeds 5%."
    )
