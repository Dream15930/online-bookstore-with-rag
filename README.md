# 网上书店 Online Bookstore

一个前后端分离的网上书店系统,带基于 RAG 的智能客服助手。

## 功能

- **用户端**:注册登录、图书浏览与搜索、购物车、下单购买、订单跟踪、图书评价
- **管理后台**:图书 / 订单 / 用户 / 评价管理,销售数据报表
- **智能客服**:基于 RAG 的知识库问答(配送、退换货、会员政策、图书导读)+ 实时数据库查询(销量榜、价格、库存)

## 技术栈

| 模块 | 目录 | 技术 |
|---|---|---|
| 前端 | `bookstore-frontend/` | Vue 3 + Vite 5 + Element Plus + Pinia + Vue Router + ECharts |
| 后端 | `bookstore-backend/` | Spring Boot 3.2 + MyBatis-Plus + Spring Security(JWT)+ MySQL |
| 智能客服 | `python-AI/` | FastAPI + LangChain + DeepSeek + ChromaDB + sentence-transformers |

## 目录结构

```
online-bookstore/
├── README.md
├── bookstore.sql          # 数据库初始化脚本(建库 + 建表 + 种子数据)
├── bookstore-backend/     # Spring Boot 后端(端口 8080)
├── bookstore-frontend/    # Vue 前端(端口 3000)
└── python-AI/             # FastAPI + RAG 智能客服(端口 8000)
```

## 前置依赖

- JDK 17+
- Maven 3.8+
- Node.js 18+
- Python 3.11+
- MySQL 8

## 启动步骤

### 1. 数据库

```bash
mysql -u root -p < bookstore.sql
mysql -u root -p < payment-kafka.sql
```

脚本会创建数据库 `bookstore_new` 并写入表结构与示例数据。

首次设置管理员时，先在书店注册自己的账号，再由数据库管理员在 `bookstore_new` 中执行以下语句。将示例用户名换成刚注册的用户名，然后退出书店并重新登录。

```sql
UPDATE users SET role = 'admin' WHERE username = 'your-local-account';
```

### 2. 后端(端口 8080)

需要先设置环境变量(无默认值的变量必须提供):

```bash
# Windows PowerShell
$env:DB_HOST="localhost"; $env:DB_PORT="3306"; $env:DB_NAME="bookstore_new"
$env:DB_USERNAME="root"; $env:DB_PASSWORD="你的数据库密码"
$env:JWT_SECRET="至少32字符的随机字符串"

# Linux/macOS
export DB_HOST=localhost DB_PORT=3306 DB_NAME=bookstore_new
export DB_USERNAME=root DB_PASSWORD=你的数据库密码
export JWT_SECRET=至少32字符的随机字符串

cd bookstore-backend
mvn spring-boot:run
```

### 3. 智能客服(端口 8000)

```bash
cd python-AI
# 安装依赖(建议用虚拟环境)
pip install -r requirements.txt

# 配置密钥:复制模板并填入 DeepSeek API Key 与数据库连接
cp .env.example .env      # 然后编辑 .env

python api.py
```

> 首次启动会从 HuggingFace 下载两个本地模型(embedding + rerank,合计约 840MB),需要联网且耗时较长。下载后可复用缓存。
> 启动时会自动读取 `knowledge/*.md` 建立向量索引(基于文件哈希,内容不变则跳过)。

### 4. 前端(端口 3000)

```bash
cd bookstore-frontend
npm install
npm run dev
```

开发模式下 Vite 已配置代理:`/api/chat` → 8000(智能客服),`/api` → 8080(后端)。

打开 http://localhost:3000 即可访问。

## 支付与 Kafka 本地联调

`payment-kafka.sql` 只初始化结构，包括书店的支付记录、订单事件任务、发货提醒，以及模拟支付平台的支付单和回调任务。已有书店数据库时可单独执行此文件。

在书店后端和 `mock-payment-platform` 的启动环境中设置相同的 `PAYMENT_CALLBACK_SECRET`。书店的 `JWT_SECRET` 使用单独生成的值。模拟支付平台还需要 `PAYMENT_DB_USERNAME` 和 `PAYMENT_DB_PASSWORD`，对应拥有 `mock_payment` 权限的 MySQL 用户。在 `mock-payment-platform` 目录执行 `mvn spring-boot:run`，平台默认监听 `8082`。

启动本地 Kafka，创建订单事件 Topic 和死信 Topic：

```text
docker run -d --name bookstore-kafka -p 127.0.0.1:9092:9092 apache/kafka:4.2.2
docker exec bookstore-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic order-events --partitions 1 --replication-factor 1
docker exec bookstore-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic order-events.DLT --partitions 1 --replication-factor 1
```

容器已创建时用 `docker start bookstore-kafka`。书店直接在本机运行时，Kafka 默认地址是 `localhost:9092`。书店在 Docker 中运行时，通过 `KAFKA_BOOTSTRAP_SERVERS` 和 `PAYMENT_PLATFORM_BASE_URL` 配置容器可访问的地址。

书店确认付款时，在一个 MySQL 事务里更新订单并写入 `order_event_tasks`。调度器发布事件到 Kafka，消费者写入 `order_shipping_reminders`。这张表可用于验证消费结果和重复消费的幂等性。

## RAG 检索评估

```bash
cd python-AI
python eval/evaluate.py
```

在 `eval/questions.jsonl`（29 条正样本 + 25 条负样本）上的实测结果：

| 指标 | 数值 |
|---|---|
| Recall@5（向量召回） | 100.0% |
| Recall@3（CrossEncoder 重排后） | 100.0% |
| Recall@3（不做重排，仅截断） | 96.6% |
| 重排增益 | +3.4% |
| MRR@3 | 0.983 |

判定标准：片段来源文件 == 金标准文件 且正文包含金标准关键词（不手标段落）。

> 注意：Recall / MRR 只衡量**排序能力**，`evaluate.py` 计算它们时不套用阈值。
> 用户实际能否拿到答案另受阈值影响，见下方「阈值取舍」。

**切分策略的影响**（同一评测集）：

| 切分方式 | 重排增益 | 说明 |
|---|---|---|
| 按空行硬切（初版） | **-3.3%** | 硬切产生「纯标题行」「承上启下套话」等无实体信息的 chunk，对任何泛化 query 都能打高分，把真命中挤出 top-3 |
| 按 Markdown 章节切分（当前） | **+3.4%** | 一章一 chunk + 前置短标题，单块上限 120 字，避免多主题长段落稀释证据 |

**重排模型选型**：初版用 `cross-encoder/mmarco-mMiniLMv2-L12-H384-v1`（MS MARCO 英文语料训练），
中文 query 的 logits 尺度极不稳定（命中片段跨度 -6.09 ~ +6.23），排序尚可但绝对值无法当阈值使用。
换为中文专用 `BAAI/bge-reranker-base` 后：

| | mmarco-mMiniLMv2（英文） | bge-reranker-base（中文） |
|---|---|---|
| 分数范围 | 未归一化 logits，约 -6 ~ +6 | sigmoid 后 0 ~ 1 相关度概率 |
| MRR@3 | 0.954 | **0.983** |
| 正样本 top1 最低分 | -6.09 | **0.2831** |
| 负样本 top1 最高分 | -0.85 | 0.9920 |

### 阈值取舍：为什么不存在「完美阈值」

先说结论：**负样本最高分 0.9920 超过 25/29 的正样本，任何阈值都无法可靠分离。**
原因是评测集里有一类「主题命中但知识库未作答」的负样本：

| 问题 | 知识库实际内容 | 重排分数 |
|---|---|---|
| 会员折扣和优惠券能叠加使用吗？ | 「叠加规则**以活动页面说明为准**」（等于没答） | **0.9920** |
| 积分多久到账？ | 只讲了「怎么获得积分」，没讲「多久到账」 | 0.8453 |
| 金卡会员具体打几折？ | 只写「等级越高折扣越大」，没给数字 | 0.6695 |

这暴露了语义相似度的**固有盲区**：它判断的是「是否提到该话题」，而非「是否给出了答案」。
0.9920 那条方向完全正确、字面高度重合，但那段话并没有回答问题。

因此只能选工作点（`evaluate.py` 会打印这三个）：

| 工作点 | 阈值 | 漏放（负样本被放行） | 误杀（正样本被拒） |
|---|---|---|---|
| 保守（漏放优先） | 0.9938 | 0/25（0%） | 25/29（86%，不可用） |
| **均衡（当前采用）** | **0.7404** | **3/25（12%）** | **3/29（10%）** |
| 宽松（误杀优先） | 0.2831 | 13/25（52%） | 0/29（0%） |

当前取均衡点 `RAG_SCORE_THRESHOLD = 0.7404`——追求零漏放会把 86% 的正样本一并拒掉，完全不可用，
说明单靠调阈值已到极限。

> 真正的解法不是继续调阈值，而是在重排之后加一层「**可答性判定**」：让 LLM 或 NLI 模型
> 判断「这段片段能否直接回答该问题」，不能则拒答。这属于当前实现的已知局限，见下方。

**已知局限（主动记录，未实现）**：

- **语义相似度 ≠ 可答性**：如上，同主题但未作答的片段会得高分，当前仅靠 prompt 约束让 LLM 不编造，
  护栏停留在提示词层而非代码层。
- **评测集规模小**：54 条样本定出的阈值是当前知识库下的经验值，不是通用常数，
  语料或模型一变即失效。
- **单轮检索**：不支持多轮追问式的检索改写（如「那它呢？」无法解析指代）。

> 换 embedding / rerank 模型、改切分策略或改知识库后，必须重跑 `eval/evaluate.py` 重新定阈值。

## 默认端口

| 服务 | 端口 |
|---|---|
| 前端 | 3000 |
| 后端 | 8080 |
| 智能客服 | 8000 |
| MySQL | 3306 |

## 环境变量

**后端**(`bookstore-backend`):

| 变量 | 说明 | 默认值 |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` | 数据库连接 | localhost / 3306 / bookstore_new |
| `DB_USERNAME` / `DB_PASSWORD` | 数据库账号 | `root` / 运行时提供 |
| `JWT_SECRET` | JWT 签名密钥(**必填**,≥32 字符) | 无 |
| `CORS_ORIGINS` | 允许的前端来源 | http://localhost:3000 |

**智能客服**(`python-AI/.env`):见 `python-AI/.env.example`,需填 `DEEPSEEK_BASE_URL`、`DEEPSEEK_API_KEY` 与数据库连接。

> ⚠️ `.env` 与 `application-prod.yml` 均含敏感信息,已被 `.gitignore` 忽略,请勿提交。
