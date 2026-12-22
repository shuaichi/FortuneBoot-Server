package com.fortuneboot.customize.accessLog;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.EnumUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.JakartaServletUtil;
import com.fortuneboot.common.enums.BasicEnumUtil;
import com.fortuneboot.common.enums.common.OperationStatusEnum;
import com.fortuneboot.common.enums.common.RequestMethodEnum;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.entity.system.SysOperationLogEntity;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Collection;
import java.util.Map;

/**
 * @author valarchie
 */
@Slf4j
public class OperationLogModel extends SysOperationLogEntity {

    public static final int MAX_DATA_LENGTH = 512;

    private final HttpServletRequest request = ServletHolderUtil.getRequest();

    public void fillOperatorInfo() {
        String ip = com.fortuneboot.common.utils.ip.IpUtil.getSafeClientIp(request);
        setOperatorIp(ip);
        try {
            SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
            if (loginUser != null) {
                this.setUsername(loginUser.getUsername());
            }
        } catch (Exception ignored) {
            // 匿名公开接口或非认证上下文不强制要求登录态
        }
        this.setOperationTime(DateUtil.date());
    }

    public void fillRequestInfo(final JoinPoint joinPoint, AccessLog accessLog, Object jsonResult) {
        this.setRequestUrl(request != null ? StrUtil.nullToEmpty(request.getRequestURI()) : "");
        String className = joinPoint.getTarget().getClass().getName();
        String methodName = joinPoint.getSignature().getName();
        this.setCalledMethod(StrUtil.format("{}.{}()", className, methodName));

        RequestMethodEnum requestMethodEnum = (request != null && StrUtil.isNotBlank(request.getMethod()))
                ? EnumUtil.fromStringQuietly(RequestMethodEnum.class, request.getMethod())
                : null;
        this.setRequestMethod(requestMethodEnum != null
                ? requestMethodEnum.getValue()
                : RequestMethodEnum.UNKNOWN.getValue());

        if (accessLog.isSaveRequestData()) {
            recordRequestData(joinPoint);
        }
        if (accessLog.isSaveResponseData() && jsonResult != null) {
            this.setOperationResult(StrUtil.sub(JacksonUtil.toSanitizedJson(jsonResult), 0, MAX_DATA_LENGTH));
        }
    }

    public void fillAccessLogInfo(AccessLog log) {
        this.setBusinessType(log.businessType().ordinal());
        this.setRequestModule(log.title());
        this.setOperatorType(log.operatorType().ordinal());
    }

    public void fillStatus(Exception e) {
        if (e != null) {
            this.setStatus(OperationStatusEnum.FAIL.getValue());
            this.setErrorStack(StrUtil.sub(StrUtil.nullToEmpty(e.getMessage()), 0, MAX_DATA_LENGTH));
        } else {
            this.setStatus(OperationStatusEnum.SUCCESS.getValue());
        }
    }

    /**
     * 记录请求参数（统一兼容 GET/POST/PUT/PATCH/DELETE 及无路径变量请求，消除 paramsMap 为空时的 NPE）
     */
    private void recordRequestData(JoinPoint joinPoint) {
        StringBuilder combined = new StringBuilder();
        if (request != null) {
            Object uriVars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            if (uriVars instanceof Map<?, ?> paramsMap && !paramsMap.isEmpty()) {
                combined.append(paramsMap).append(" ");
            }
        }
        String argJson = argsArrayToString(joinPoint.getArgs());
        if (StrUtil.isNotBlank(argJson)) {
            combined.append(argJson);
        }
        this.setOperationParam(StrUtil.sub(combined.toString().trim(), 0, MAX_DATA_LENGTH));
    }

    private String argsArrayToString(Object[] paramsArray) {
        StringBuilder params = new StringBuilder();
        if (paramsArray != null) {
            for (Object o : paramsArray) {
                if (o != null && !isCanNotBeParseToJson(o)) {
                    try {
                        params.append(JacksonUtil.toSanitizedJson(o)).append(",");
                    } catch (Exception e) {
                        log.debug("操作日志参数序列化跳过复杂对象: {}", o.getClass().getName(), e);
                    }
                }
            }
        }
        return params.toString().trim();
    }

    public boolean isCanNotBeParseToJson(final Object o) {
        Class<?> clazz = o.getClass();
        if (clazz.isArray()) {
            return MultipartFile.class.isAssignableFrom(clazz.getComponentType());
        } else if (o instanceof Collection<?> collection) {
            return collection.stream().anyMatch(MultipartFile.class::isInstance);
        } else if (o instanceof Map<?, ?> map) {
            return map.values().stream().anyMatch(MultipartFile.class::isInstance);
        }
        return o instanceof MultipartFile
                || o instanceof HttpServletRequest
                || o instanceof HttpServletResponse
                || o instanceof BindingResult;
    }
}
