"""Deterministic project-level checks for repository-wide architecture rules."""

from pathlib import PurePosixPath
from typing import Any

from app.schemas.validation import RuleViolation


_CENTRAL_VECTOR_STORE = "app/vector_store/qdrant.py"
_INFRASTRUCTURE_CONSTRUCTORS = {
    "qdrant_client": "QdrantClient",
    "sentence_transformers": "SentenceTransformer",
}
_TEST_PATH_PARTS = {"test", "tests"}


class RepositoryRuleChecker:
    """Checks repository invariants that cannot be judged from one file."""

    @classmethod
    def check_adr_0010(
        cls,
        file_summaries: list[dict[str, Any]],
    ) -> list[RuleViolation]:
        violations: list[RuleViolation] = []

        for summary in file_summaries:
            file_path = summary.get("file_path", "")
            if summary.get("error") or cls._is_test_file(file_path):
                continue

            import_bindings = cls._import_bindings(summary.get("imports", []))
            if cls._is_central_store(file_path):
                continue

            for call in summary.get("calls", []):
                constructor = cls._called_infrastructure_constructor(
                    call.get("target", ""),
                    import_bindings,
                )
                if constructor is None:
                    continue

                violations.append(
                    RuleViolation(
                        rule_id="ADR-0010",
                        severity="error",
                        reason=(
                            f"{file_path}:{call['lineno']} constructs "
                            f"{constructor} outside the shared vector-store "
                            "implementation."
                        ),
                        suggestion=(
                            "Use the shared vector_store from "
                            "app.vector_store.qdrant instead of constructing "
                            "Qdrant or embedding dependencies in a consumer."
                        ),
                    )
                )

        return violations

    @staticmethod
    def _is_test_file(file_path: str) -> bool:
        path = PurePosixPath(file_path.replace("\\", "/"))
        return (
            any(part.lower() in _TEST_PATH_PARTS for part in path.parts)
            or path.name.lower().startswith("test_")
            or path.name.lower().endswith("_test.py")
        )

    @staticmethod
    def _is_central_store(file_path: str) -> bool:
        normalized = PurePosixPath(file_path.replace("\\", "/")).as_posix()
        return (
            normalized == _CENTRAL_VECTOR_STORE
            or normalized.endswith(f"/{_CENTRAL_VECTOR_STORE}")
        )

    @staticmethod
    def _import_bindings(imports: list[dict[str, Any]]) -> dict[str, set[str]]:
        bindings: dict[str, set[str]] = {}
        for imported in imports:
            module = imported.get("module", "")
            names = imported.get("names", [])
            aliases = imported.get("aliases", [])
            if module not in _INFRASTRUCTURE_CONSTRUCTORS:
                continue

            constructor = _INFRASTRUCTURE_CONSTRUCTORS[module]
            local_names = bindings.setdefault(constructor, set())
            for index, name in enumerate(names):
                alias = aliases[index] if index < len(aliases) else None
                if name == constructor:
                    local_names.add(alias or name)
                elif (
                    name == module
                    or name == module.split(".")[0]
                    or alias is not None
                ):
                    bound_module = alias or name
                    local_names.add(f"{bound_module}.{constructor}")
                    local_names.add(
                        f"{bound_module.split('.')[0]}.{constructor}"
                    )
        return bindings

    @staticmethod
    def _called_infrastructure_constructor(
        target: str,
        bindings: dict[str, set[str]],
    ) -> str | None:
        for constructor, imported_names in bindings.items():
            if target in imported_names or any(
                target.endswith(f".{name}") for name in imported_names
            ):
                return constructor
        return None
