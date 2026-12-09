package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.TestSetResponse;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.TestSetService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/certification/test-sets")
@PreAuthorize("hasRole('AGENT_AGENCE')")
public class TestSetController {

    private final TestSetService service;

    public TestSetController(TestSetService service) {
        this.service = service;
    }

    @GetMapping
    public List<TestSetResponse> list(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return service.list(activeOnly).stream().map(TestSetResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TestSetResponse> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("name") String name,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam("taskType") String taskType,
            @RequestParam("recordCount") int recordCount,
            @RequestParam(value = "subgroupAttributes", required = false) List<String> subgroupAttributes) {
        var created = service.upload(name, description, taskType, recordCount, subgroupAttributes,
                file, CurrentUser.current());
        return ResponseEntity.status(HttpStatus.CREATED).body(TestSetResponse.from(created));
    }

    @PostMapping("/{id}/retire")
    public TestSetResponse retire(@PathVariable UUID id) {
        return TestSetResponse.from(service.retire(id));
    }
}
