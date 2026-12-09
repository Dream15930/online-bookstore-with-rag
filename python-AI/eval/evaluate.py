"""检索效果评估。

用法（在 python-AI/ 目录下）:
    python eval/evaluate.py

输出:召回/重排各阶段的命中率、MRR、重排增益，以及正负样本的重排分数分布，
     并给出阈值建议。结果可直接粘进 README / 简历。

判定「命中」的标准:片段的来源文件 == gold_source 且片段正文包含 gold_keyword。
只标到「文件 + 关键词」级别，不手标段落，降低标注成本。
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from rag.config import TOP_K_RERANK, TOP_K_RETRIEVE  # noqa: E402
from rag.retriever import retrieve, rerank_scored  # noqa: E402

QUESTIONS_FILE = Path(__file__).resolve().parent / "questions.jsonl"


def load_questions():
    items = []
    with open(QUESTIONS_FILE, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                items.append(json.loads(line))
    return items


def is_hit(chunk, gold_source, gold_keyword):
    text, source = chunk[0], chunk[1]
    return source == gold_source and gold_keyword in text


def first_hit_rank(chunks, gold_source, gold_keyword):
    """返回第一个命中片段的位置（1 起），没命中返回 None。"""
    for rank, chunk in enumerate(chunks, start=1):
        if is_hit(chunk, gold_source, gold_keyword):
            return rank
    return None


def percentile(values, p):
    if not values:
        return float("nan")
    ordered = sorted(values)
    idx = min(len(ordered) - 1, max(0, int(round(p / 100.0 * (len(ordered) - 1)))))
    return ordered[idx]


def main():
    questions = load_questions()
    positives = [q for q in questions if q["type"] == "positive"]
    negatives = [q for q in questions if q["type"] == "negative"]

    recall5_hits = 0      # 召回阶段 @TOP_K_RETRIEVE 是否命中
    recall3_hits = 0      # 重排后 @TOP_K_RERANK 是否命中
    recall5_hits_before_rerank = 0  # 重排前，前 TOP_K_RERANK 条内的命中（用于算重排增益）
    mrr_sum = 0.0
    pos_top_scores = []
    failures = []

    for q in positives:
        query = q["q"]
        gold_source = q["gold_source"]
        gold_keyword = q["gold_keyword"]

        recalled = retrieve(query, top_k=TOP_K_RETRIEVE)
        reranked = rerank_scored(query, recalled, top_k=TOP_K_RERANK)

        if first_hit_rank(recalled, gold_source, gold_keyword) is not None:
            recall5_hits += 1
        if first_hit_rank(recalled[:TOP_K_RERANK], gold_source, gold_keyword) is not None:
            recall5_hits_before_rerank += 1

        rank = first_hit_rank(reranked, gold_source, gold_keyword)
        if rank is not None:
            recall3_hits += 1
            mrr_sum += 1.0 / rank
        else:
            failures.append(query)

        if reranked:
            pos_top_scores.append(reranked[0][3])

    # 负样本：取重排后最高分，衡量「无关问题会不会被硬答」
    neg_top_scores = []
    for q in negatives:
        reranked = rerank_scored(q["q"], retrieve(q["q"], top_k=TOP_K_RETRIEVE), top_k=TOP_K_RERANK)
        if reranked:
            neg_top_scores.append(reranked[0][3])

    n = len(positives) or 1
    recall5 = recall5_hits / n
    recall3 = recall3_hits / n
    recall3_before = recall5_hits_before_rerank / n
    mrr = mrr_sum / n

    print("=" * 62)
    print("RAG 检索评估结果")
    print("=" * 62)
    print(f"正样本数: {len(positives)}    负样本数: {len(negatives)}")
    print(f"召回参数: retrieve top-{TOP_K_RETRIEVE} → rerank top-{TOP_K_RERANK}")
    print()
    print(f"Recall@{TOP_K_RETRIEVE}（向量召回阶段）      : {recall5:.3f}  ({recall5_hits}/{n})")
    print(f"Recall@{TOP_K_RERANK}（重排后）             : {recall3:.3f}  ({recall3_hits}/{n})")
    print(f"Recall@{TOP_K_RERANK}（若不做重排，仅截断） : {recall3_before:.3f}  ({recall5_hits_before_rerank}/{n})")
    print(f"重排增益 ΔRecall                         : {recall3 - recall3_before:+.3f}")
    print(f"MRR@{TOP_K_RERANK}                          : {mrr:.3f}")
    print()

    pos_p10 = percentile(pos_top_scores, 10)
    pos_median = percentile(pos_top_scores, 50)
    pos_min = min(pos_top_scores) if pos_top_scores else float("nan")
    neg_max = max(neg_top_scores) if neg_top_scores else float("nan")
    neg_median = percentile(neg_top_scores, 50) if neg_top_scores else float("nan")

    # 阈值的可行区间：必须 > 负样本最高分（否则无关问题会被当成命中），
    # 同时 < 正样本最低分（否则真命中会被误拒）。
    # 注意正样本的下沿是最小值而不是 P10——用 P10 会把 P10 以下的真命中静默误杀。
    if neg_top_scores and neg_max < pos_min:
        suggested = (neg_max + pos_min) / 2
        basis = "负样本最高分与正样本最低分之间（两类完全分离）"
        separable = True
    elif neg_top_scores:
        # 两类重叠，不存在同时「零漏放 + 零误杀」的阈值。
        # 注意：当负样本分数高到接近满分（如「主题命中但知识库未作答」），
        # 追求零漏放会把绝大多数正样本一并拒掉，完全不可用。
        # 因此不硬取单一规则，而是给出三个可解释的工作点，由使用者按业务取舍。
        candidates = sorted(set(neg_top_scores) | set(pos_top_scores))

        def rate(t):
            fp = sum(1 for s in neg_top_scores if s >= t)
            fn = sum(1 for s in pos_top_scores if s < t)
            return fp, fn

        balanced = min(candidates, key=lambda t: sum(rate(t)))                    # 总错误最少
        conservative = min(candidates, key=lambda t: (rate(t)[0], rate(t)[1]))    # 漏放优先
        permissive = min(candidates, key=lambda t: (rate(t)[1], rate(t)[0]))      # 误杀优先

        print("  可选的三个工作点（语义相似度无法区分「提到话题」与「给出答案」，")
        print("  因此没有唯一正确答案，需按业务取舍）：")
        for label, t, note in [
            ("保守（漏放优先）", conservative, "尽量不让弱相关内容进 LLM，代价是误杀多"),
            ("均衡（总错误最少）", balanced, "漏放与误杀总数最少"),
            ("宽松（误杀优先）", permissive, "尽量不漏答真问题，代价是漏放多"),
        ]:
            fp, fn = rate(t)
            print(f"    {label}: {t:.4f}  →  漏放 {fp}/{len(neg_top_scores)}"
                  f"（{fp / max(1, len(neg_top_scores)):.0%}）"
                  f"  误杀 {fn}/{len(pos_top_scores)}"
                  f"（{fn / max(1, len(pos_top_scores)):.0%}）  {note}")

        suggested = balanced
        basis = "两类分数重叠，默认取「均衡」工作点（总错误最少），见上方三个可选工作点"
        separable = False
    else:
        suggested = pos_min
        basis = "正样本最低分（无负样本可比）"
        separable = False

    rejected_pos = [s for s in pos_top_scores if s < suggested]
    accepted_neg = [s for s in neg_top_scores if s >= suggested]

    print("重排分数分布（决定 RAG_SCORE_THRESHOLD）")
    print(f"  正样本 top1 分数: 最小={pos_min:.4f}  P10={pos_p10:.4f}  "
          f"中位数={pos_median:.4f}  P90={percentile(pos_top_scores, 90):.4f}")
    print(f"  负样本 top1 分数: 最大={neg_max:.4f}  中位数={neg_median:.4f}")
    print(f"  建议阈值: {suggested:.4f}  ({basis})")
    print(f"  该阈值下: 误拒正样本 {len(rejected_pos)}/{len(pos_top_scores)} "
          f"({len(rejected_pos) / max(1, len(pos_top_scores)):.1%})，"
          f"漏放负样本 {len(accepted_neg)}/{len(neg_top_scores)}")
    if not separable:
        overlap = sum(1 for ns in neg_top_scores for ps in pos_top_scores if ns > ps)
        print("  [告警] 正负样本分数重叠，单靠重排分数无法可靠分离两类。")
        if neg_top_scores and neg_max >= pos_median:
            print(f"  [严重] 负样本最高分 {neg_max:.4f} 已达到正样本中位数 {pos_median:.4f} 量级，"
                  "说明存在「主题命中但未作答」的负样本（如知识库答『以页面为准』）。"
                  "语义相似度只能判断「是否提到该话题」，无法判断「是否给出了答案」，"
                  "这是 bi-encoder / cross-encoder 的固有盲区。")
            print("  改进方向：在重排后增加一层「可答性判定」（LLM 或 NLI 模型判断片段能否直接回答问题），"
                  "而不是继续调阈值。")
        else:
            print("  建议检查切分粒度或换 rerank 模型。")
    print()

    if failures:
        print(f"重排后仍未命中的问题（{len(failures)} 条，可用来发现知识库缺口）:")
        for q in failures:
            print(f"  - {q}")
        print()

    print("Markdown 版（可粘进 README）:")
    print()
    print("| 指标 | 数值 |")
    print("|---|---|")
    print(f"| Recall@{TOP_K_RETRIEVE}（向量召回） | {recall5:.1%} |")
    print(f"| Recall@{TOP_K_RERANK}（CrossEncoder 重排后） | {recall3:.1%} |")
    print(f"| 重排增益 | {recall3 - recall3_before:+.1%} |")
    print(f"| MRR@{TOP_K_RERANK} | {mrr:.3f} |")
    print(f"| 阈值 {suggested:.4f} 下误拒正样本 | {len(rejected_pos)}/{len(pos_top_scores)} |")
    print(f"| 阈值 {suggested:.4f} 下漏放负样本 | {len(accepted_neg)}/{len(neg_top_scores)} |")


if __name__ == "__main__":
    main()
