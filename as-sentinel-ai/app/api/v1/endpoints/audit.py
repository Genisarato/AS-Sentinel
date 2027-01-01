import os
from fastapi import APIRouter, HTTPException, status, Depends
from app.schemas.validation import (
    FileAnalysisError,
    ProjectAuditRequest,
    ProjectAuditResponse,
    FileValidationResult,
)
from app.services.project_scanner import ProjectScanner
from app.services.context_builder import ASTContextBuilder
from app.services.rule_retriever import ArchitectureRuleRetriever
from app.services.architecture_evaluator import ArchitectureEvaluator
from app.services.repository_rule_checker import RepositoryRuleChecker
from app.vector_store.qdrant import vector_store

router = APIRouter()
_PROJECT_LEVEL_RULE_IDS = {"ADR-0010"}


def get_rule_retriever() -> ArchitectureRuleRetriever:
    return ArchitectureRuleRetriever(
        qdrant_client=vector_store.client,
        embedding_model=vector_store.encoder,
        collection_name=vector_store.collection_name,
    )


def get_evaluator() -> ArchitectureEvaluator:
    return ArchitectureEvaluator(
        ollama_base_url=os.getenv("OLLAMA_BASE_URL", "http://localhost:11434"),
        model_name=os.getenv("OLLAMA_MODEL", "qwen2.5-coder:7b")
    )


@router.post("/", response_model=ProjectAuditResponse, status_code=status.HTTP_200_OK)
def audit_project(
    payload: ProjectAuditRequest,
    retriever: ArchitectureRuleRetriever = Depends(get_rule_retriever),
    evaluator: ArchitectureEvaluator = Depends(get_evaluator),
):
    if not os.path.isdir(payload.directory_path):
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Directory '{payload.directory_path}' not found."
        )

    scanner = ProjectScanner(
        payload.directory_path,
        extensions=payload.extensions,
        exclusions=payload.exclusions,
    )
    scanned_files = scanner.scan()

    validation_results: list[FileValidationResult] = []
    scan_errors: list[FileAnalysisError] = []
    retrieved_project_rule_ids: set[str] = set()
    total_violations = 0

    for file_summary in scanned_files:
        if "error" in file_summary:
            scan_errors.append(
                FileAnalysisError(
                    file_path=file_summary["file_path"],
                    message=file_summary["error"],
                )
            )
            continue

        file_path = file_summary["file_path"]
        semantic_context = ASTContextBuilder.build_file_context(file_summary)
        applicable_rules = retriever.retrieve_relevant_rules(
            file_context=semantic_context,
            top_k=payload.top_k_rules,
            score_threshold=payload.score_threshold
        )
        retrieved_project_rule_ids.update(
            rule["rule_id"]
            for rule in applicable_rules
            if rule["rule_id"] in _PROJECT_LEVEL_RULE_IDS
        )
        local_rules = [
            rule
            for rule in applicable_rules
            if rule["rule_id"] not in _PROJECT_LEVEL_RULE_IDS
        ]

        file_result = evaluator.evaluate_file(
            file_path=file_path,
            file_context=semantic_context,
            retrieved_rules=local_rules
        )

        total_violations += len(file_result.violations)
        validation_results.append(file_result)

    project_violations = (
        RepositoryRuleChecker.check_adr_0010(scanned_files)
        if "ADR-0010" in retrieved_project_rule_ids
        else []
    )
    total_violations += len(project_violations)
    is_complete = not scan_errors

    return ProjectAuditResponse(
        directory_path=payload.directory_path,
        total_files_scanned=len(validation_results),
        total_files_failed=len(scan_errors),
        total_violations=total_violations,
        is_project_compliant=(total_violations == 0 and is_complete),
        is_complete=is_complete,
        project_violations=project_violations,
        errors=scan_errors,
        results=validation_results
    )