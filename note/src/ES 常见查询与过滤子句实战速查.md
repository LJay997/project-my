## ES 常见查询与过滤子句实战速查

先记一个总规则：**`query` 下面只能放一个查询对象**；单条件直接写，多条件用 `bool` 组合。

### 1. 叶子查询 vs 复合查询

| 类型 | 作用 | 常见例子 |
|---|---|---|
| **叶子查询** | 查“某个字段满足什么条件” | `match`、`term`、`range`、`exists`、`wildcard` |
| **复合查询** | 把多个查询组合起来 | `bool`、`constant_score`、`dis_max` |

`term`、`match`、`range` 都是叶子查询；`bool` 是复合查询。

### 2. 单条件：直接放在 `query` 下

| 场景 | 写法 | 示例 |
|---|---|---|
| 全文检索 | `match` | `{"match":{"title":"手机"}}` |
| 多字段检索 | `multi_match` | `{"multi_match":{"query":"手机","fields":["title","desc"]}}` |
| 精确匹配 | `term` | `{"term":{"status.keyword":"active"}}` |
| 多值精确 | `terms` | `{"terms":{"status":["active","draft"]}}` |
| 范围筛选 | `range` | `{"range":{"age":{"gte":20,"lte":30}}}` |
| 字段存在 | `exists` | `{"exists":{"field":"email"}}` |
| 查全部 | `match_all` | `{"match_all":{}}` |

### 3. 多条件：用 `bool` 组合

| 子句 | 逻辑 | 是否算分 | 适用场景 |
|---|---|---|---|
| `must` | AND | ✅ 算分 | 必须匹配，且希望参与排序 |
| `filter` | AND | ❌ 不算分 | 状态、类型、时间范围、ID 等精确过滤 |
| `should` | OR | ✅ 算分 | 可选匹配，命中越多越相关 |
| `must_not` | NOT | ❌ 不算分 | 必须排除 |



### 4. 实战选型规则

| 需求 | 推荐写法 |
|---|---|
| 只查一个字段 | 直接写 `match` / `term` / `range` |
| 多个条件都要满足 | `bool.must` + `bool.filter` |
| 文本搜索 + 精确过滤 | 文本放 `must`，精确值放 `filter` |
| 任一条件满足即可 | `bool.should` + `minimum_should_match` |
| 排除某些数据 | `bool.must_not` |
| 不需要排序，只过滤 | 全部放 `filter` |

### 5. 常用组合模板

**文本搜索 + 精确过滤：**

```json
{
  "query": {
    "bool": {
      "must": [
        { "match": { "title": "手机" } }
      ],
      "filter": [
        { "term": { "status": "on_sale" } },
        { "range": { "price": { "gte": 1000, "lte": 5000 } } }
      ]
    }
  }
}
```

**OR 条件：**

```json
{
  "query": {
    "bool": {
      "should": [
        { "term": { "brand": "华为" } },
        { "term": { "brand": "小米" } }
      ],
      "minimum_should_match": 1
    }
  }
}
```

**排除条件：**

```json
{
  "query": {
    "bool": {
      "must": [
        { "match": { "title": "手机" } }
      ],
      "must_not": [
        { "term": { "status": "offline" } }
      ]
    }
  }
}
```

### 6. 几个高频坑

- `text` 字段不要用 `term` 查，容易匹配不到；精确匹配用 `.keyword`。
- `filter` 和 `must_not` 不算分，性能更好，适合缓存。
- `should` 单独出现时，默认至少要命中一个；配合 `must/filter` 时只是加分项。
- `match` 只支持一个字段；多字段用 `multi_match` 或 `bool`。

一句话总结：**单条件直接写叶子查询；多条件用 `bool`；要算分放 `must/should`，不要算分放 `filter/must_not`。**

下面按 **结构关键字、桶聚合、指标聚合、管道聚合、排序/分页/控制** 整理。

### ES aggs 关键字速查表

| 关键字 | 类别 | 作用 | 示例 |
|---|---|---|---|
| `aggs` / `aggregations` | 结构 | 聚合入口，和 `query` 同级 | `"aggs": { ... }` |
| `size` | 结构 | 外层 `size: 0` 表示不返回文档；桶聚合里表示返回前 N 个桶 | `"size": 0` |
| `field` | 通用 | 指定参与聚合的字段 | `"field": "status.keyword"` |
| `terms` | 桶聚合 | 按字段值分组，类似 `GROUP BY` | `"terms": {"field": "city.keyword"}` |
| `range` | 桶聚合 | 按自定义数值范围分组 | `"range": {"field": "age", "ranges": [...]}` |
| `histogram` | 桶聚合 | 按固定数值间隔分组 | `"histogram": {"field": "price", "interval": 100}` |
| `date_histogram` | 桶聚合 | 按时间间隔分组 | `"date_histogram": {"field": "create_time", "calendar_interval": "day"}` |
| `filter` | 桶聚合 | 把满足条件的文档放进一个桶 | `"filter": {"term": {"status": 1}}` |
| `avg` | 指标聚合 | 求平均值 | `"avg": {"field": "balance"}` |
| `sum` | 指标聚合 | 求和 | `"sum": {"field": "amount"}` |
| `min` / `max` | 指标聚合 | 最小值 / 最大值 | `"max": {"field": "price"}` |
| `stats` | 指标聚合 | 返回 count、min、max、avg、sum | `"stats": {"field": "price"}` |
| `cardinality` | 指标聚合 | 去重计数，近似值 | `"cardinality": {"field": "user_id"}` |
| `value_count` | 指标聚合 | 统计字段非空文档数 | `"value_count": {"field": "email"}` |
| `top_hits` | 指标聚合 | 取每个桶内最匹配的若干文档 | `"top_hits": {"size": 3}` |
| `buckets_path` | 管道聚合 | 指定管道聚合要引用的子聚合路径 | `"buckets_path": "sales>total"` |
| `derivative` | 管道聚合 | 计算相邻桶差值，常用于环比 | `"derivative": {"buckets_path": "total"}` |
| `cumulative_sum` | 管道聚合 | 累计求和 | `"cumulative_sum": {"buckets_path": "total"}` |
| `bucket_script` | 管道聚合 | 对多个指标做自定义计算 | `"bucket_script": {"script": "..."}` |
| `bucket_selector` | 管道聚合 | 根据计算结果过滤桶 | `"bucket_selector": {"buckets_path": {...}, "script": "..."}` |
| `max_bucket` / `min_bucket` | 管道聚合 | 找最大/最小桶 | `"max_bucket": {"buckets_path": "months>sales"}` |
| `order` | 排序 | 控制桶排序，可按 `_count`、`_key`、子聚合排序 | `"order": {"_count": "desc"}` |
| `min_doc_count` | 控制 | 桶最少文档数，低于则不返回 | `"min_doc_count": 1` |
| `shard_size` | 控制 | 每个分片返回的桶数，影响精度 | `"shard_size": 100` |
| `missing` | 控制 | 字段缺失时归入指定值 | `"missing": "unknown"` |
| `include` / `exclude` | 控制 | 过滤桶，支持正则或精确值 | `"include": ["active", "draft"]` |
| `gap_policy` | 控制 | 处理空桶策略，如 `skip`、`insert_zeros` | `"gap_policy": "skip"` |

### 一句话记忆

- **`aggs` 是入口**；
- **`terms/range/histogram/date_histogram` 负责分组**；
- **`avg/sum/max/min/stats/cardinality` 负责计算**；
- **`buckets_path/derivative/cumulative_sum/bucket_script` 负责对聚合结果再计算**；
- **`order/min_doc_count/shard_size/missing` 负责排序和控制输出**。

---
需要我结合具体业务场景，帮你设计一份完整的聚合查询DSL模板，方便直接套用吗？

---
需要我为你整理一份ES索引创建时的字段类型与分词器配置最佳实践模板吗？
