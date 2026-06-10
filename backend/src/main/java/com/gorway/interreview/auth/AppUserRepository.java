package com.gorway.interreview.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 用户账号仓库。
 */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * 注册时检查邮箱是否已被占用，忽略大小写。
     */
    boolean existsByEmailIgnoreCase(String email);

    /**
     * 登录时按邮箱查找用户，忽略大小写。
     */
    Optional<AppUser> findByEmailIgnoreCase(String email);
}
