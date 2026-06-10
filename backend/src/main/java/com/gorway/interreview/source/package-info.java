/**
 * 资料导入业务。
 *
 * <p>导入入口接收用户的 Markdown 文档，创建 {@code SourceDocument} 与异步
 * {@code ImportJob}，随后把文档切成片段、调用 AI/规则抽题、合并到题库，
 * 并为新题生成复习卡。</p>
 *
 * <p>这里的核心概念是“来源”和“题目”分离：同一道题可以被多个资料引用，
 * 删除资料时只清理已经没有来源引用的孤儿题，避免误删用户题库中的复用内容。</p>
 */
package com.gorway.interreview.source;
