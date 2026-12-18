package com.fortuneboot.runner;

import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.BookTemplateBo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/**
 * 账本模板Runner（使用项目统一的 Jackson 3 工具类，兼容 GraalVM Native Image）
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/17 00:15
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class BookTemplateRunner implements ApplicationRunner {

    private final ApplicationScopeBo applicationScopeBo;

    @Override
    public void run(ApplicationArguments args) {
        Resource resource = new ClassPathResource("book-template.json");
        try (InputStream in = resource.getInputStream()) {
            List<BookTemplateBo> templates = JacksonUtil.fromList(in, BookTemplateBo.class);
            List<BookTemplateBo> safeList = templates == null ? Collections.emptyList() : List.copyOf(templates);
            applicationScopeBo.setBookTemplateBoList(safeList);
            log.info("[启动初始化] 账本模板加载完成，共加载 {} 个内置账本模板", safeList.size());
        } catch (Exception e) {
            applicationScopeBo.setBookTemplateBoList(Collections.emptyList());
            log.error("[启动初始化] 加载 book-template.json 失败，已降级为空模板列表", e);
        }
    }
}
