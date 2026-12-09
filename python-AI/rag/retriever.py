"""检索与重排"""
from typing import List, Tuple

from .config import SCORE_THRESHOLD, TOP_K_RERANK, TOP_K_RETRIEVE
from .indexer import embed_chunk, get_collection, get_cross_encoder

# (text, source, chunk_index)
Chunk = Tuple[str, str, int]
# (text, source, chunk_index, rerank_score)
ScoredChunk = Tuple[str, str, int, float]


def retrieve(query: str, top_k: int = TOP_K_RETRIEVE) -> List[Chunk]:
    """向量召回，返回 [(text, source, chunk_index)]。"""
    collection = get_collection()
    count = collection.count()
    if count == 0:
        return []

    result = collection.query(
        query_embeddings=[embed_chunk(query)],
        n_results=min(top_k, count),
        include=["documents", "metadatas"],
    )
    documents = result["documents"][0]
    metadatas = result["metadatas"][0]
    return [
        (doc, meta.get("source", "未知"), meta.get("chunk_index", -1))
        for doc, meta in zip(documents, metadatas)
    ]


def rerank_scored(
    query: str, candidates: List[Chunk], top_k: int = TOP_K_RERANK
) -> List[ScoredChunk]:
    """CrossEncoder 打分，降序取前 top_k，保留分数以便评估与阈值过滤。"""
    if not candidates:
        return []
    pairs = [(query, text) for text, _, _ in candidates]
    scores = get_cross_encoder().predict(pairs)
    ranked = sorted(zip(candidates, scores), key=lambda item: item[1], reverse=True)
    return [(*candidate, float(score)) for candidate, score in ranked[:top_k]]


def rerank(query: str, candidates: List[Chunk], top_k: int = TOP_K_RERANK) -> List[Chunk]:
    """CrossEncoder 打分，降序取前 top_k（只要文本信息）。"""
    return [(text, source, idx) for text, source, idx, _ in rerank_scored(query, candidates, top_k)]


def retrieve_and_rerank_detailed(query: str) -> List[ScoredChunk]:
    """召回 + 重排，带分数。给评估脚本用，不做阈值过滤。"""
    return rerank_scored(query, retrieve(query))


def retrieve_and_rerank(query: str) -> List[Chunk]:
    """召回 + 重排，返回最终命中片段。

    若最高分低于阈值，说明知识库里没有真正相关的内容，返回空列表，
    让上层走「暂无相关内容，建议联系人工客服」的兜底，而不是把弱相关内容
    硬塞给 LLM（弱相关内容是幻觉的主要诱因）。
    """
    scored = rerank_scored(query, retrieve(query))
    if not scored or scored[0][3] < SCORE_THRESHOLD:
        return []
    return [(text, source, idx) for text, source, idx, _ in scored]
