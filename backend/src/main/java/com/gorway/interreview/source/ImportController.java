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

@RestController
@RequestMapping("/api")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    @PostMapping("/documents/imports/text")
    public Result<ImportResponse> importText(@Valid @RequestBody ImportTextRequest request) {
        return Result.ok(importService.importText(request));
    }

    @GetMapping("/documents")
    public Result<List<SourceDocumentResponse>> listDocuments() {
        return Result.ok(importService.listDocuments());
    }

    @DeleteMapping("/documents/{documentId}")
    public Result<Void> deleteDocument(@PathVariable UUID documentId) {
        importService.deleteDocument(documentId);
        return Result.ok(null);
    }

    @GetMapping("/import-jobs/latest")
    public Result<ImportJobResponse> getLatestJob() {
        return Result.ok(importService.getLatestJob());
    }

    @GetMapping("/import-jobs/{jobId}")
    public Result<ImportJobResponse> getJob(@PathVariable UUID jobId) {
        return Result.ok(importService.getJob(jobId));
    }
}
