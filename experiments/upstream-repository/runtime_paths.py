"""Normalize package runtime paths without widening the declared-file allowlist."""
import pathlib
def relative(raw):
    path=pathlib.PurePosixPath(raw)
    if path.is_absolute() or ".." in path.parts:
        raise ValueError("Unsafe archive path: "+raw)
    if not path.parts:
        return None
    parts=path.parts
    if parts[0] in ("RELOC","texmf-dist"):
        parts=parts[1:]
    if not parts or parts[0] not in ("tex","bibtex"):
        return None
    return "/".join(parts)
