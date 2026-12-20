package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.exception.ApiFieldError;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class PaginationSupport {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    public Pageable forSources(Integer page, Integer size) {
        return build(
                page,
                size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))
        );
    }

    public Pageable forRejections(Integer page, Integer size) {
        return build(
                page,
                size,
                Sort.by(Sort.Order.asc("rowNumber"), Sort.Order.asc("id"))
        );
    }

    private Pageable build(Integer pageParam, Integer sizeParam, Sort sort) {
        int page = pageParam == null ? 0 : pageParam;
        int size = sizeParam == null ? DEFAULT_PAGE_SIZE : sizeParam;

        List<ApiFieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new ApiFieldError("page", "VALIDATION_ERROR", "page must be greater than or equal to 0"));
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            errors.add(new ApiFieldError(
                    "size",
                    "VALIDATION_ERROR",
                    "size must be between 1 and " + MAX_PAGE_SIZE
            ));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Pagination parameters are invalid",
                    errors
            );
        }
        return PageRequest.of(page, size, sort);
    }
}
