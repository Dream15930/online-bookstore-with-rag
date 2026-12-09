"""RAG 检索配置：路径、模型、检索参数"""
import os
from pathlib import Path

# python-AI 项目根目录（rag/ 的上一级）
BASE_DIR = Path(__file__).resolve().parent.parent

KNOWLEDGE_DIR = BASE_DIR / "knowledge"
CHROMA_DIR = BASE_DIR / "chroma_db"

# 向量化与重排模型（本地 sentence-transformers，首次运行会从 HuggingFace 下载）
# text2vec-base-chinese 在 Recall@5 上已做到 100%（召回阶段无漏检），无需更换。
EMBEDDING_MODEL = os.getenv("RAG_EMBEDDING_MODEL", "shibing624/text2vec-base-chinese")
# 重排原用 cross-encoder/mmarco-mMiniLMv2-L12-H384-v1（MS MARCO 英文语料训练），
# 中文 query 的 logits 尺度不稳定（命中片段跨度达 -6.09 ~ +6.23），排序尚可但
# 绝对值无法当全局阈值使用。换为中文专用 bge-reranker-base。
RERANK_MODEL = os.getenv("RAG_RERANK_MODEL", "BAAI/bge-reranker-base")

COLLECTION_NAME = "bookstore_knowledge"

# 检索参数：向量召回 5 条 → 重排取前 3 条
TOP_K_RETRIEVE = int(os.getenv("RAG_TOP_K_RETRIEVE", "5"))
TOP_K_RERANK = int(os.getenv("RAG_TOP_K_RERANK", "3"))

# 重排分数阈值：最高分低于该值视为「知识库没有相关内容」，走兜底而非硬答。
# bge-reranker-base 的输出是 sigmoid 归一化后的 0~1 相关度概率，越高越相关。
#
# 评测集：29 条正样本 + 25 条负样本（其中 15 条是「主题命中但知识库未作答」的
# 对抗样本，如「金卡会员打几折」——KB 只写『等级越高折扣越大』，没有具体数字）。
#
# 实测分布（eval/evaluate.py）：
#   正样本 top1: 最小=0.2831  P10=0.7404  中位数=0.9671  P90=0.9938
#   负样本 top1: 最大=0.9920  中位数=0.3242
#   负样本最高分（0.9920）已超过 25/29 的正样本，两类无法可靠分离。
#
# 这是语义相似度的固有盲区：它能判断「是否提到该话题」，无法判断「是否给出了答案」。
# 「会员折扣和优惠券能叠加吗」命中『叠加规则以活动页面为准』，方向完全正确，
# 得分 0.9920 —— 但这段并没有回答问题。
#
# 因此不存在零误判阈值，只能选工作点。当前取「均衡」：
#   漏放 3/25（12%）  误杀 3/29（10%）  总错误最少
# 另两个可选工作点见 eval/evaluate.py 输出：
#   保守 0.9938 → 漏放 0/25，误杀 25/29（86%，不可用）
#   宽松 0.2831 → 漏放 13/25（52%），误杀 0/29
#
# 真正的解法不是继续调阈值，而是在重排后加一层「可答性判定」
# （用 LLM 或 NLI 模型判断片段能否直接回答该问题），见 README「已知局限」。
#
# 换 embedding/rerank 模型、改切分策略或改知识库后，必须重跑评估重新定值。
SCORE_THRESHOLD = float(os.getenv("RAG_SCORE_THRESHOLD", "0.7404"))
