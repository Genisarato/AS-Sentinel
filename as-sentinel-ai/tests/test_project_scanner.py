import os

from app.services.project_scanner import ProjectScanner


def test_project_scanner_scans_nested_python_files_and_ignores_non_python(tmp_path):
    (tmp_path / "service.py").write_text(
        "import sys\nclass Service:\n    pass\n",
        encoding="utf-8",
    )
    nested = tmp_path / "domain"
    nested.mkdir()
    (nested / "model.py").write_text(
        "class Model:\n    def save(self):\n        pass\n",
        encoding="utf-8",
    )
    (tmp_path / "README.md").write_text("# not Python", encoding="utf-8")

    results = ProjectScanner(str(tmp_path)).scan()
    by_path = {result["file_path"]: result for result in results}

    assert set(by_path) == {"service.py", os.path.join("domain", "model.py")}
    assert by_path["service.py"]["classes"][0]["name"] == "Service"
    assert by_path[os.path.join("domain", "model.py")]["classes"][0]["methods"] == [
        {
            "name": "save",
            "lineno": 2,
            "end_lineno": 3,
            "is_async": False,
            "decorators": [],
        }
    ]


def test_project_scanner_ignores_configured_directories(tmp_path):
    ignored = tmp_path / ".venv"
    ignored.mkdir()
    (ignored / "third_party.py").write_text("class Ignored: pass", encoding="utf-8")
    visible = tmp_path / "visible.py"
    visible.write_text("class Visible: pass", encoding="utf-8")

    results = ProjectScanner(str(tmp_path)).scan()

    assert [result["file_path"] for result in results] == ["visible.py"]


def test_project_scanner_filters_extensions_and_exclusion_patterns(tmp_path):
    (tmp_path / "included.py").write_text("class Included: pass", encoding="utf-8")
    (tmp_path / "ignored.txt").write_text("not Python", encoding="utf-8")
    excluded_dir = tmp_path / "generated"
    excluded_dir.mkdir()
    (excluded_dir / "generated.py").write_text(
        "class Generated: pass",
        encoding="utf-8",
    )
    (tmp_path / "ignored_test.py").write_text(
        "class IgnoredTest: pass",
        encoding="utf-8",
    )

    results = ProjectScanner(
        str(tmp_path),
        extensions=["py"],
        exclusions=["generated", "*_test.py"],
    ).scan()

    assert [result["file_path"] for result in results] == ["included.py"]


def test_project_scanner_keeps_sibling_files_when_excluding_nested_directory(tmp_path):
    excluded = tmp_path / "package" / "generated"
    excluded.mkdir(parents=True)
    (excluded / "generated.py").write_text(
        "class Generated: pass",
        encoding="utf-8",
    )
    sibling = tmp_path / "package" / "api.py"
    sibling.write_text("class Api: pass", encoding="utf-8")

    results = ProjectScanner(
        str(tmp_path),
        exclusions=[os.path.join("package", "generated")],
    ).scan()

    assert [result["file_path"] for result in results] == [
        os.path.join("package", "api.py")
    ]


def test_project_scanner_rejects_unsupported_extensions(tmp_path):
    try:
        ProjectScanner(str(tmp_path), extensions=[".py", ".java"])
    except ValueError as error:
        assert str(error) == "The project scanner currently supports only .py files"
    else:
        raise AssertionError("Unsupported file extensions must be rejected")


def test_project_scanner_reports_invalid_python_without_stopping(tmp_path):
    (tmp_path / "broken.py").write_text("class Broken(", encoding="utf-8")
    (tmp_path / "valid.py").write_text("class Valid: pass", encoding="utf-8")

    results = ProjectScanner(str(tmp_path)).scan()
    by_path = {result["file_path"]: result for result in results}

    assert "error" in by_path["broken.py"]
    assert "broken.py" in by_path["broken.py"]["error"]
    assert by_path["valid.py"]["classes"][0]["name"] == "Valid"


def test_project_scanner_reports_directory_walk_errors(tmp_path, monkeypatch):
    inaccessible = tmp_path / "restricted"

    def walk_with_error(root, onerror):
        onerror(PermissionError(13, "access denied", str(inaccessible)))
        return iter(())

    monkeypatch.setattr("app.services.project_scanner.os.walk", walk_with_error)

    results = ProjectScanner(str(tmp_path)).scan()

    assert results[0]["file_path"] == "restricted"
    assert "access denied" in results[0]["error"]