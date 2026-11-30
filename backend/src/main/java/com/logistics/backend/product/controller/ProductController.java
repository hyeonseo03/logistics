package com.logistics.backend.product.controller;

import com.logistics.backend.product.dto.HomeResponse;
import com.logistics.backend.product.dto.ProductResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import com.logistics.backend.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    // GET /api/products, GET /api/products?categoryId=1
    @GetMapping
    public List<ProductResponse> getProducts(@RequestParam(required = false) Long categoryId) {
        return productService.getProducts(categoryId);
    }

    // GET /api/products/home : 홈 화면 (오늘의 특가 · 지금 많이 팔리는 · 세일 · 신상품)
    @GetMapping("/home")
    public HomeResponse getHome() {
        return productService.getHome();
    }

    // GET /api/products/best?limit=30 : 최근 7일 많이 팔린 순
    @GetMapping("/best")
    public List<ProductResponse> getBest(@RequestParam(defaultValue = "30") @Min(1) @Max(100) int limit) {
        return productService.getBest(limit);
    }

    // GET /api/products/1
    @GetMapping("/{id}")
    public ProductResponse getProduct(@PathVariable Long id) {
        return productService.getProduct(id);
    }
}
