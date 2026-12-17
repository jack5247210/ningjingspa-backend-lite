package com.example.ningjingspa.controller;

import com.example.ningjingspa.entity.EssentialOil;
import com.example.ningjingspa.service.OilShopService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/oils")
public class OilAdminController {

    @Autowired
    private OilShopService oilShopService;

    @Value("${app.base-url}")
    private String baseUrl;

    @Value("${app.upload.local-dir}")
    private String localUploadDir; // 新增：本地上传目录，例如 "public/assets"

    @GetMapping
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<List<EssentialOil>> getAll(@RequestParam(name = "category", required = false) String category) {
        try {
            List<EssentialOil> oils;
            if (category != null && !category.isEmpty()) {
                oils = oilShopService.getOilsByCategory(category);
            } else {
                oils = oilShopService.getAllOilsForAdmin();
            }
            return ResponseEntity.ok(oils);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<EssentialOil> getById(@PathVariable Integer id) {
        return ResponseEntity.ok(oilShopService.getOilById(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<EssentialOil> create(@RequestBody EssentialOil oil) {
        return ResponseEntity.ok(oilShopService.createOil(oil));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<EssentialOil> update(@PathVariable Integer id, @RequestBody EssentialOil oil) {
        return ResponseEntity.ok(oilShopService.updateOil(id, oil));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable("id") Integer id) {
        oilShopService.deleteOil(id);
        return ResponseEntity.noContent().build();
    }

    // ========== 图片上传接口（存储到 public/assets，返回纯文件名） ==========
    @PostMapping("/upload-image")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file) {
        try {
            String safeFileName = com.example.ningjingspa.security.UploadValidator.saveValidatedImage(file, localUploadDir);
            return ResponseEntity.ok(Map.of("url", safeFileName));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "圖片上傳失敗"));
        }
    }
}