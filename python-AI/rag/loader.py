"""知识库文档加载与切分

早期实现按空行（\\n\\n）直接硬切，导致大量「半句导语」成为独立 chunk：
纯标题行（如 `## 联系客服`）、承上启下的套话（如「不确定读什么时，可以先想清楚…」）
既不含实体信息，又能和任何泛化 query 产生较高相似度，重排时会把真正命中的段落挤下去。

现在的做法：
1. 以 Markdown 二级标题(`##`)为界，一个章节切成一个 chunk，保留章节内的段落结构；
2. 每个 chunk 前置一个**短标题**（如【联系客服】），补足上下文又不引入大量重复噪声；
3. 单章节内容过长时按段落二次切分，但每个子块都带同一个短标题。

注意：合并只在章节**内部**进行，绝不跨章节——跨章节合并会让金标准段落被其他章节内容稀释。
"""
from pathlib import Path
from typing import List

from .config import KNOWLEDGE_DIR

# 切分策略版本号：策略变化时必须改它，否则 indexer 的 md5 检查会认为文件未变而跳过重建
CHUNKER_VERSION = "v4"

# 单个 chunk 的目标上限（字符）。超过则按段落二次切分。
# 取 120 是因为实测发现：多主题长章节（如「配送与物流」同时讲时效、运费、物流查询、预售）
# 会把具体问题的证据稀释，导致 CrossEncoder 打低分，被阈值误杀。
MAX_CHUNK_CHARS = 120


def _section_title(heading: str) -> str:
    """只取叶子标题名，如 '## 联系客服' -> '联系客服'。"""
    return heading.lstrip("#").strip()


def _split_by_sections(content: str) -> List[tuple]:
    """按二级及以下标题切出 [(短标题, 正文)]，一级标题视为文档名不计入。"""
    sections: List[tuple] = []
    title = ""
    body: List[str] = []

    def flush():
        text = "\n".join(body).strip()
        if text:
            sections.append((title, text))

    for raw in content.split("\n"):
        line = raw.strip()
        if line.startswith("#"):
            flush()
            body = []
            level = len(line) - len(line.lstrip("#"))
            title = "" if level <= 1 else _section_title(line)
            continue
        if line:
            body.append(line)
    flush()
    return sections


def _take_pieces(body: str) -> List[str]:
    """超长章节按段落切成不超过 MAX_CHUNK_CHARS 的片段。"""
    if len(body) <= MAX_CHUNK_CHARS:
        return [body]

    pieces: List[str] = []
    buffer = ""
    for para in body.split("\n"):
        candidate = f"{buffer}\n{para}" if buffer else para
        if len(candidate) > MAX_CHUNK_CHARS and buffer:
            pieces.append(buffer)
            buffer = para
        else:
            buffer = candidate
    if buffer:
        pieces.append(buffer)
    return pieces


def split_into_chunks(doc_file: str) -> List[str]:
    with open(doc_file, "r", encoding="utf-8") as f:
        content = f.read()

    chunks: List[str] = []
    for title, body in _split_by_sections(content):
        for piece in _take_pieces(body):
            prefix = f"【{title}】\n" if title else ""
            chunks.append(f"{prefix}{piece}")
    return chunks


def iter_knowledge_files() -> List[Path]:
    """列出 knowledge/ 下的 .md / .txt 文件（目录不存在返回空列表）。"""
    if not KNOWLEDGE_DIR.exists():
        return []
    files = list(KNOWLEDGE_DIR.glob("*.md")) + list(KNOWLEDGE_DIR.glob("*.txt"))
    return sorted(files)
