package com.smartresume.system.controller;

import com.smartresume.common.api.ApiResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateCheckResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequest;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequestResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateStatusResponse;
import com.smartresume.system.dto.SystemUpdateDtos.VersionResponse;
import com.smartresume.system.service.SystemUpdateService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/update")
public class SystemUpdateController {

    private final SystemUpdateService systemUpdateService;

    public SystemUpdateController(SystemUpdateService systemUpdateService) {
        this.systemUpdateService = systemUpdateService;
    }

    @GetMapping("/version")
    public ApiResponse<VersionResponse> getVersion() {
        return ApiResponse.success(systemUpdateService.getVersion());
    }

    @GetMapping("/check")
    public ApiResponse<UpdateCheckResponse> check(@RequestParam(defaultValue = "false") boolean force) {
        return ApiResponse.success(systemUpdateService.check(force));
    }

    @PostMapping("/request")
    public ApiResponse<UpdateRequestResponse> requestUpdate(@Valid @RequestBody UpdateRequest request) {
        return ApiResponse.success(systemUpdateService.requestUpdate(request));
    }

    @GetMapping("/status")
    public ApiResponse<UpdateStatusResponse> getStatus() {
        return ApiResponse.success(systemUpdateService.getStatus());
    }
}
