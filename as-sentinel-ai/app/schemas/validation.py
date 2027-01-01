from typing import List
from pydantic import BaseModel, Field
from pydantic import field_validator


class RuleViolation(BaseModel):
    rule_id: str = Field(..., description="ID de la regla o ADR infringida (ex: ADR-001)")
    severity: str = Field(..., description="Nivell de gravetat: error, warning, info")
    reason: str = Field(..., description="Explicació tècnica clara de per què el fitxer infringeix la regla")
    suggestion: str = Field(..., description="Com refactoritzar o corregir el codi per complir la regla")

class FileValidationResult(BaseModel):
    file_path: str
    is_compliant: bool = Field(..., description="True si no hi ha cap violació d'arquitectura, False en cas contrari")
    violations: List[RuleViolation] = Field(default_factory=list)


class FileAnalysisError(BaseModel):
    file_path: str
    message: str


class ProjectAuditRequest(BaseModel):
    directory_path: str = Field(..., description="Ruta del projecte a auditar")
    top_k_rules: int = Field(default=3, ge=1, le=10)
    score_threshold: float = Field(default=0.35, ge=0.0, le=1.0)
    extensions: List[str] = Field(default_factory=lambda: [".py"])
    exclusions: List[str] = Field(default_factory=list)

    @field_validator("extensions")
    @classmethod
    def validate_extensions(cls, extensions: List[str]) -> List[str]:
        normalized = [
            extension.strip().lower()
            if extension.strip().startswith(".")
            else f".{extension.strip().lower()}"
            for extension in extensions
        ]
        if not normalized or any(extension != ".py" for extension in normalized):
            raise ValueError("The project scanner currently supports only .py files")
        return list(dict.fromkeys(normalized))

class ProjectAuditResponse(BaseModel):
    directory_path: str
    total_files_scanned: int
    total_files_failed: int
    total_violations: int
    is_project_compliant: bool
    is_complete: bool
    project_violations: List[RuleViolation] = Field(default_factory=list)
    errors: List[FileAnalysisError] = Field(default_factory=list)
    results: List[FileValidationResult]