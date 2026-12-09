package com.qq.ijay997.mp.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.qq.ijay997.mp.dto.CacheExperimentResult;
import com.qq.ijay997.mp.entity.Product;

import java.math.BigDecimal;
import java.util.List;

public interface ProductService extends IService<Product> {

    IPage<Product> pageByPrice(BigDecimal minPrice, long current, long size);

    List<Product> listByCondition(String name, BigDecimal minPrice, BigDecimal maxPrice);

    List<Product> listClassifiedAndUnclassified();

    CacheExperimentResult experimentFirstLevelCacheSameSession(Long id);

    CacheExperimentResult experimentFirstLevelCacheDiffSession(Long id);

    Product queryInNewSession(Long id);

    Product NEVER(Long id);

    Product NOT_SUPPORTED(Long id);
}
