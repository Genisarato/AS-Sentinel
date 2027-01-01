import fnmatch
import os
from pathlib import PurePosixPath
from typing import Any, Dict, List, Optional

from app.services.ast_parser import CodeASTParser


class ProjectScanner:
    DEFAULT_IGNORE_DIRS = {
        ".venv",
        "venv",
        "__pycache__",
        ".git",
        ".pytest_cache",
        "build",
        "dist",
    }

    def __init__(
        self,
        root_dir: str,
        ignore_dirs: Optional[List[str]] = None,
        extensions: Optional[List[str]] = None,
        exclusions: Optional[List[str]] = None,
    ):
        self.root_dir = root_dir
        self.ignore_dirs = self.DEFAULT_IGNORE_DIRS.union(ignore_dirs or [])
        self.extensions = {
            self._normalize_extension(extension)
            for extension in (extensions or [".py"])
        }
        if not self.extensions:
            raise ValueError("At least one file extension must be configured")
        if self.extensions != {".py"}:
            raise ValueError("The project scanner currently supports only .py files")
        self.exclusions = [
            self._normalize_pattern(pattern)
            for pattern in (exclusions or [])
            if pattern.strip()
        ]

    def scan(self) -> List[Dict[str, Any]]:
        results: List[Dict[str, Any]] = []

        def report_walk_error(error: OSError) -> None:
            error_path = error.filename or self.root_dir
            results.append({
                "file_path": os.path.relpath(error_path, self.root_dir),
                "error": str(error),
            })

        for root, dirs, files in os.walk(self.root_dir, onerror=report_walk_error):
            relative_root = os.path.relpath(root, self.root_dir)
            dirs[:] = [
                directory
                for directory in dirs
                if directory not in self.ignore_dirs
                and not self._is_excluded(
                    os.path.join(relative_root, directory)
                    if relative_root != "."
                    else directory
                )
            ]

            for file in files:
                full_path = os.path.join(root, file)
                rel_path = os.path.relpath(full_path, self.root_dir)
                if (
                    not file.lower().endswith(tuple(self.extensions))
                    or os.path.islink(full_path)
                    or self._is_excluded(rel_path)
                ):
                    continue
                try:
                    with open(full_path, "r", encoding="utf-8") as source_file:
                        code_content = source_file.read()

                    parser = CodeASTParser(code_content, file_path=rel_path)
                    results.append(parser.get_summary())
                except (OSError, UnicodeError, SyntaxError) as error:
                    results.append({
                        "file_path": rel_path,
                        "error": str(error),
                    })
        return results

    @staticmethod
    def _normalize_extension(extension: str) -> str:
        normalized = extension.strip().lower()
        return normalized if normalized.startswith(".") else f".{normalized}"

    @staticmethod
    def _normalize_pattern(pattern: str) -> str:
        return pattern.strip().replace("\\", "/").removeprefix("./").strip("/")

    def _is_excluded(self, path: str) -> bool:
        normalized_path = PurePosixPath(path.replace(os.sep, "/")).as_posix()
        path_parts = PurePosixPath(normalized_path).parts

        for pattern in self.exclusions:
            if "/" not in pattern and any(
                fnmatch.fnmatchcase(part, pattern) for part in path_parts
            ):
                return True
            if (
                fnmatch.fnmatchcase(normalized_path, pattern)
                or normalized_path == pattern
                or normalized_path.startswith(f"{pattern.rstrip('/')}/")
                or pattern.startswith(f"{normalized_path.rstrip('/')}/")
            ):
                return True

        return False