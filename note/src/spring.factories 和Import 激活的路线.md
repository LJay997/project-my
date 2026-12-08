这两条路线**不是并列关系**，而是：**`@Import` 是 Spring 框架层面的“导入入口”，`spring.factories` 是 Spring Boot 层面的“候选清单文件”。**  
Spring Boot 的自动配置，本质上也是靠 `@Import(AutoConfigurationImportSelector.class)` 触发的。

### 1. `@Import` 激活路线：Spring 框架机制

`@Import` 由 Spring Framework 提供，在解析 `@Configuration` 配置类时处理。

```text
@Configuration / @SpringBootApplication
  → 解析 @Import
  → 处理 ImportSelector / DeferredImportSelector / ImportBeanDefinitionRegistrar
  → 返回或注册 BeanDefinition
  → 加入 Spring 容器
```

`@Import` 支持三种常见用法：

| 用法 | 作用 | 典型例子 |
|---|---|---|
| `@Import(XxxConfig.class)` | 直接导入配置类 | 自定义配置拆分 |
| `@Import(XxxSelector.class)` | 动态返回要导入的类名 | `@EnableAsync` |
| `@Import(XxxRegistrar.class)` | 手动注册 BeanDefinition | `@MapperScan` |

比如 `@EnableAsync` 就是典型 `@Import` 路线：

```text
@EnableAsync
  → @Import(AsyncConfigurationSelector.class)
  → 返回 ProxyAsyncConfiguration
  → 注册 AsyncAnnotationBeanPostProcessor
  → 给 @Async 方法创建代理
```

它**不依赖 `spring.factories`**，谁标注 `@EnableAsync`，谁才会触发。

### 2. `spring.factories` / `AutoConfiguration.imports` 路线：Spring Boot 自动装配

这条路线是 Spring Boot 在 `@Import` 之上做的扩展。

```text
@SpringBootApplication
  → @EnableAutoConfiguration
  → @Import(AutoConfigurationImportSelector.class)
  → 读取各 jar 中的候选清单
  → 2.6 及以前：META-INF/spring.factories
  → 2.7+ / 3.x：AutoConfiguration.imports
  → @ConditionalOnXxx 条件过滤
  → 注册自动配置类
```

旧版写法：

```properties
org.springframework.boot.autoconfigure.EnableAutoConfiguration=\
  com.example.MyAutoConfiguration
```

新版写法：

```text
com.example.MyAutoConfiguration
```

文件路径是：

```text
META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

所以，`spring.factories` 并不是脱离 `@Import` 的另一套入口，它只是 **`AutoConfigurationImportSelector` 读取候选自动配置类的来源之一**。

### 3. 关键区别

| 维度 | `@Import` 路线 | `spring.factories` / `AutoConfiguration.imports` 路线 |
|---|---|---|
| 层级 | Spring Framework | Spring Boot |
| 触发方式 | 配置类上显式标注 `@Import` | 只要 jar 在 classpath 上即可被发现 |
| 作用 | 导入指定类、选择器、注册器 | 登记自动配置候选类 |
| 是否必须写注解 | 是 | 否，但底层仍由 `@EnableAutoConfiguration` 的 `@Import` 触发 |
| 典型场景 | `@EnableAsync`、`@MapperScan` | `spring-boot-starter-web` 等自动配置 |

### 4. 一句话总结

- **`@Import` 是“怎么把类导入容器”的机制。**
- **`spring.factories` / `AutoConfiguration.imports` 是“告诉 Spring Boot 有哪些自动配置候选类”的清单。**
- Spring Boot 自动配置最终仍然是通过：

```text
@EnableAutoConfiguration
  → @Import(AutoConfigurationImportSelector.class)
  → 读取 spring.factories / AutoConfiguration.imports
```

完成的。

所以不能简单说成“一种是 `spring.factories`，一种是 `@Import`”。更准确地说：**Spring Boot 自动配置 = `@Import` 入口 + 清单文件候选 + `@Conditional` 条件过滤。**

---
需要我为你梳理 Spring Boot 启动时自动配置类的完整加载与执行源码链路吗？
