package com.fortuneboot.service.login;

import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.constant.Constants.Token;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;

/**
 * token验证处理
 *
 * @author valarchie
 */
@Slf4j
@Getter
@Component
@RequiredArgsConstructor
public class TokenService {

    /**
     * 自定义令牌标识
     */
    @Value("${token.header}")
    private String header;

    /**
     * 令牌秘钥
     */
    @Value("${token.secret:}")
    private String secret;

    @Value("${db.sqlite.path:./data/fortuneboot.db}")
    private String sqliteDbPath;

    @Value("${fortuneboot.secret-file:}")
    private String secretFile;

    @Value("${fortuneboot.secret-persist-enabled:true}")
    private boolean secretPersistEnabled = true;

    @jakarta.annotation.PostConstruct
    public void initEphemeralSecretIfAbsent() {
        if (StrUtil.isBlank(this.secret)) {
            com.fortuneboot.common.config.LocalSecretBootstrap.SecretBundle bundle =
                    com.fortuneboot.common.config.LocalSecretBootstrap.resolveOrGenerate(
                            this.secretFile, this.sqliteDbPath, this.secretPersistEnabled);
            this.secret = bundle.tokenSecret();
            if (bundle.persisted()) {
                log.info("未显式注入 TOKEN_SECRET，已加载数据目录持久化的实例专属 JWT 签名密钥（重启后会话保持有效）");
            } else {
                log.warn("未配置 TOKEN_SECRET，已生成本次启动专用的临时随机 JWT 签名密钥（重启后旧令牌将失效，多实例部署请配置固定 TOKEN_SECRET）");
            }
        }
    }

    /**
     * 过期时间，30天
     */
//    private static final Long EXP_TIME = 20 * 1000L;
    private static final Long EXP_TIME = 24 * 30 * 60 * 60 * 1000L;

    /**
     * 自动刷新token的时间，当过期时间不足autoRefreshTime的值的时候，会触发刷新用户登录缓存的时间
     * 比如这个值是20,   用户是8点登录的， 8点半缓存会过期， 当过8.10分的时候，就少于20分钟了，便触发
     * 刷新登录用户的缓存时间
     */
    @Value("${token.autoRefreshTime}")
    private long autoRefreshTime;

    private final CacheService cacheService;

    /**
     * 获取用户身份信息
     *
     * @return 用户信息
     */
    public SystemLoginUser getLoginUser(HttpServletRequest request, HttpServletResponse response) {
        return getLoginUser(request, response, true);
    }

    public SystemLoginUser getLoginUser(HttpServletRequest request, HttpServletResponse response, boolean allowRefresh) {
        // 获取请求携带的令牌
        String token = getTokenFromRequest(request);
        if (StrUtil.isNotEmpty(token)) {
            try {
                Claims claims = parseToken(token);
                // 解析对应的权限以及用户信息
                String uuid = (String) claims.get(Token.LOGIN_USER_KEY);
                if (StrUtil.isBlank(uuid)) {
                    throw new ApiException(ErrorCode.Client.INVALID_TOKEN);
                }
                SystemLoginUser loginUser = cacheService.loginUserCache.getObjectById(uuid);

                // 如果 loginUser 为 null，说明缓存过期或用户登出
                if (loginUser == null) {
                    throw new ApiException(ErrorCode.Client.INVALID_TOKEN);
                }

                // 检查是否需要刷新 JWT（仅当允许刷新且剩余有效期在 (0, autoRefreshTime] 区间内时刷新）
                if (allowRefresh && response != null) {
                    long now = System.currentTimeMillis();
                    Date exp = claims.getExpiration();
                    if (exp != null) {
                        long remaining = exp.getTime() - now;
                        long refreshThresholdMs = TimeUnit.MINUTES.toMillis(autoRefreshTime);
                        if (remaining > 0 && remaining <= refreshThresholdMs) {
                            String newToken = generateToken(MapUtil.of(Token.LOGIN_USER_KEY, loginUser.getCachedKey()));
                            response.setHeader(header, Token.PREFIX + newToken);
                        }
                    }
                }

                return loginUser;
            } catch (io.jsonwebtoken.ExpiredJwtException expiredEx) {
                log.warn("token expired.", expiredEx);
                throw new ApiException(expiredEx, ErrorCode.Client.INVALID_TOKEN);
            } catch (ApiException e) {
                throw e;
            } catch (SignatureException | MalformedJwtException | UnsupportedJwtException |
                     IllegalArgumentException jwtException) {
                log.error("parse token failed.", jwtException);
                throw new ApiException(jwtException, ErrorCode.Client.INVALID_TOKEN);
            } catch (Exception e) {
                log.error("fail to get cached user", e);
                throw new ApiException(e, ErrorCode.Client.TOKEN_PROCESS_FAILED, e.getMessage());
            }

        }
        return null;
    }

    /**
     * 创建令牌
     *
     * @param loginUser 用户信息
     * @return 令牌
     */
    public String createTokenAndPutUserInCache(SystemLoginUser loginUser) {
        loginUser.setCachedKey(IdUtil.fastUUID());

        cacheService.saveLoginUser(loginUser.getCachedKey(), loginUser);

        return generateToken(MapUtil.of(Token.LOGIN_USER_KEY, loginUser.getCachedKey()));
    }

    /**
     * 当超过20分钟，自动刷新token
     *
     * @param loginUser 登录用户
     */
    public void refreshToken(SystemLoginUser loginUser) {
        if (loginUser == null) {
            return;
        }
        boolean shouldRefresh = false;
        Long previousRefreshTime = null;
        synchronized (loginUser) {
            long currentTime = System.currentTimeMillis();
            previousRefreshTime = loginUser.getAutoRefreshCacheTime();
            if (previousRefreshTime == null || currentTime > previousRefreshTime) {
                loginUser.setAutoRefreshCacheTime(currentTime + TimeUnit.MINUTES.toMillis(autoRefreshTime));
                shouldRefresh = true;
            }
        }
        if (shouldRefresh) {
            // 在 loginUser 监视器锁外执行 DB 与缓存会话续期，避免持对象锁跨 JDBC I/O 阻塞同一会话并发请求；
            // 若底层 DB 续期异常（refreshLoginUser 返回 false 或抛异常），回退 autoRefreshCacheTime 以便后续请求自动重试，避免 15 天静默失刷新。
            boolean refreshed = false;
            try {
                refreshed = cacheService.refreshLoginUser(loginUser.getCachedKey(), loginUser);
            } finally {
                if (!refreshed) {
                    synchronized (loginUser) {
                        loginUser.setAutoRefreshCacheTime(previousRefreshTime);
                    }
                }
            }
        }
    }


    /**
     * 从数据声明生成令牌
     *
     * @param claims 数据声明
     * @return 令牌
     */
    private String generateToken(Map<String, Object> claims) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXP_TIME))
                .signWith(key)
                .claims(claims)
                .compact();
    }

    /**
     * 从令牌中获取数据声明
     *
     * @param token 令牌
     * @return 数据声明
     */
    private Claims parseToken(String token) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * 获取请求token
     *
     * @return token
     */
    private String getTokenFromRequest(HttpServletRequest request) {
        String token = request.getHeader(header);
        if (StrUtil.isNotEmpty(token) && token.startsWith(Token.PREFIX)) {
            token = StrUtil.stripIgnoreCase(token, Token.PREFIX, null);
        }
        return token;
    }

}