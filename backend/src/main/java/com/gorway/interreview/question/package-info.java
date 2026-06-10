/**
 * 题库数据模型与向量检索。
 *
 * <p>{@code Question} 是用户可练习的题目主体；{@code QuestionTopic}
 * 管理题目和主题的多对多关系；{@code QuestionEmbedding} 保存题面向量，
 * 用于导入新资料时发现语义相近的已有题。</p>
 *
 * <p>题目按用户隔离，并通过 canonical key 做精确去重；向量检索只负责提供候选，
 * 不直接决定合并。</p>
 */
package com.gorway.interreview.question;
