package com.gorway.interreview.source;

import com.gorway.interreview.common.Result;
import com.gorway.interreview.source.ImportDtos.ImportJobResponse;
import com.gorway.interreview.source.ImportDtos.ImportResponse;
import com.gorway.interreview.source.ImportDtos.ImportTextRequest;
import com.gorway.interreview.source.ImportDtos.SourceDocumentResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 资料导入与资料库接口。
 *
 * <p>控制器只负责 HTTP 映射和统一响应包装；真正的用户隔离、异步导入和删除保护都在
 * {@link ImportService} 中完成。</p>
 */
@RestController
@RequestMapping("/api")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    /**
     * 创建 Markdown 文本导入任务。
     */
    @PostMapping("/documents/imports/text")
    public Result<ImportResponse> importText(@Valid @RequestBody ImportTextRequest request) {
        return Result.ok(importService.importText(request));
    }

    /**
     * 查看当前用户的资料列表及每份资料抽出的题量。
     */
    @GetMapping("/documents")
    public Result<List<SourceDocumentResponse>> listDocuments() {
        return Result.ok(importService.listDocuments());
    }

    /**
     * 删除资料；如果任务仍在运行或资料不属于当前用户，服务层会拒绝。
     */
    @DeleteMapping("/documents/{documentId}")
    public Result<Void> deleteDocument(@PathVariable UUID documentId) {
        importService.deleteDocument(documentId);
        return Result.ok(null);
    }

    /**
     * 获取最近导入任务，供前端刷新后恢复进度显示。
     */
    @GetMapping("/import-jobs/latest")
    public Result<ImportJobResponse> getLatestJob() {
        return Result.ok(importService.getLatestJob());
    }

    /**
     * 按 jobId 查询导入进度。
     */
    @GetMapping("/import-jobs/{jobId}")
    public Result<ImportJobResponse> getJob(@PathVariable UUID jobId) {
        return Result.ok(importService.getJob(jobId));
    }
}
