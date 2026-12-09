package com.qq.ijay997.mp.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.qq.ijay997.mp.dto.CacheExperimentResult;
import com.qq.ijay997.mp.entity.Product;
import com.qq.ijay997.mp.mapper.ProductMapper;
import com.qq.ijay997.mp.service.ProductService;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.util.List;

import static org.springframework.transaction.annotation.Propagation.*;

@Service
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product> implements ProductService {

    @Override
    public IPage<Product> pageByPrice(BigDecimal minPrice, long current, long size) {
        Page<Product> page = new Page<>(current, size);
        return this.lambdaQuery()
                .ge(minPrice != null, Product::getPrice, minPrice)
                .orderByAsc(Product::getPrice)
                .page(page);
    }

    @Override
    public List<Product> listByCondition(String name, BigDecimal minPrice, BigDecimal maxPrice) {
        return this.lambdaQuery()
                .like(StringUtils.hasText(name), Product::getName, name)
                .ge(minPrice != null, Product::getPrice, minPrice)
                .le(maxPrice != null, Product::getPrice, maxPrice)
                .orderByAsc(Product::getId)
                .list();
    }

    @Override
    public List<Product> listClassifiedAndUnclassified() {
        return baseMapper.selectClassifiedAndUnclassified();
    }

    @Override
    @Transactional
    public CacheExperimentResult experimentFirstLevelCacheSameSession(Long id) {
        Product p1 = baseMapper.selectById(id);
        Product p2 = baseMapper.selectById(id);

        CacheExperimentResult result = new CacheExperimentResult();
        result.setId(id);
        result.setSameSession(true);
        result.setSameReference(p1 == p2);
        result.setFirstObjectId("Product@" + Integer.toHexString(System.identityHashCode(p1)));
        result.setSecondObjectId("Product@" + Integer.toHexString(System.identityHashCode(p2)));
        result.setFirstCaller("selectById(" + id + ") #1");
        result.setSecondCaller("selectById(" + id + ") #2 (命中一级缓存)");
        return result;
    }

    @Resource
    ApplicationContext applicationContext;
    @Override
    @Transactional
    public CacheExperimentResult experimentFirstLevelCacheDiffSession(Long id) {
        Product p1 = baseMapper.selectById(id);
        Product p2 = applicationContext.getBean(ProductService.class).queryInNewSession(id);
        Product p4 = applicationContext.getBean(ProductService.class).NOT_SUPPORTED(id);

        Product p5 = baseMapper.selectById(id);
        CacheExperimentResult result = new CacheExperimentResult();
        result.setId(id);
        result.setSameSession(false);
        result.setSameReference(p1 == p2);
        result.setFirstObjectId("Product@" + Integer.toHexString(System.identityHashCode(p1)));
        result.setSecondObjectId("Product@" + Integer.toHexString(System.identityHashCode(p2)));
        result.setFirstCaller("selectById(" + id + ") #1 (SqlSession A)");
        result.setSecondCaller("selectById(" + id + ") #2 (SqlSession B, 独立调用)");
        return result;
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public Product queryInNewSession(Long id) {
        return baseMapper.selectById(id);
    }

    @Transactional(propagation =  NEVER)
    public Product NEVER(Long id) {
        return baseMapper.selectById(id);
    }

    @Transactional(propagation =  NOT_SUPPORTED)
    public Product NOT_SUPPORTED(Long id) {
        return baseMapper.selectById(id);
    }
}
