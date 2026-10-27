package com.logistics.backend.product.controller;

import com.logistics.backend.product.dto.ImageAutoFillResponse;
import com.logistics.backend.product.dto.ImageCandidateResponse;
import com.logistics.backend.product.dto.PixabayImageRequest;
import com.logistics.backend.product.dto.ProductRequest;
import com.logistics.backend.product.dto.ProductResponse;
import com.logistics.backend.product.service.ProductImageSearchService;
import com.logistics.backend.product.service.ProductImageService;
import com.logistics.backend.product.service.ProductRegisterFacade;
import com.logistics.backend.product.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

// 관리자 상품 관리
@RestController
@RequestMapping("/api/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

    private final ProductService productService;
    private final ProductImageService productImageService;
    private final ProductImageSearchService productImageSearchService;
    private final ProductRegisterFacade productRegisterFacade;

    @GetMapping
    public List<ProductResponse> getProducts() {
        return productService.getProducts(null);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody ProductRequest request) {
        return productRegisterFacade.create(request); // imageUrl 이 비어 있으면 사진을 자동으로 찾아 넣는다
    }

    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.update(id, request);
    }

    // POST /api/admin/products/{id}/image (multipart/form-data, 파일 이름표는 "file")
    // jpg, png, webp 만, 5MB 이하. 성공하면 imageUrl 이 바뀐 상품을 돌려준다
    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProductResponse uploadImage(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return productImageService.upload(id, file);
    }

    // GET /api/admin/products/{id}/image-candidates?keyword=
    // Pixabay 사진 후보 3장. keyword 가 없으면 상품의 imageKeyword → 상품 이름으로 검색. 결과가 없으면 []
    @GetMapping("/{id}/image-candidates")
    public List<ImageCandidateResponse> getImageCandidates(@PathVariable Long id,
                                                           @RequestParam(required = false) String keyword) {
        return productImageSearchService.getCandidates(id, keyword);
    }

    // POST /api/admin/products/{id}/image/pixabay  { "pixabayId": 123 }
    // 고른 사진을 서버로 내려받아 상품 사진으로 저장한다
    @PostMapping("/{id}/image/pixabay")
    public ProductResponse applyPixabayImage(@PathVariable Long id, @Valid @RequestBody PixabayImageRequest request) {
        return productImageSearchService.applyPixabayImage(id, request.pixabayId());
    }

    // POST /api/admin/products/images/auto-fill
    // 사진이 없는 상품 전부에 사진을 자동으로 넣는다 (상품이 많으면 수십 초 걸린다)
    @PostMapping("/images/auto-fill")
    public ImageAutoFillResponse autoFillImages() {
        return productImageSearchService.fillAllMissing();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        productService.delete(id);
    }
}
