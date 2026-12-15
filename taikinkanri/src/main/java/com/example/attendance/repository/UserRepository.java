package com.example.attendance.repository;

import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** users の検索・保存。削除済み（deleted_at IS NOT NULL）は原則として対象外にする。 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsernameAndDeletedAtIsNull(String username);

    @EntityGraph(attributePaths = "department")
    Optional<User> findWithDepartmentByIdAndDeletedAtIsNull(Long id);

    /** 行ロック（SELECT ... FOR UPDATE）。同一ユーザーの打刻・管理操作を直列化する。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    boolean existsByUsernameAndDeletedAtIsNull(String username);

    boolean existsByUsernameAndDeletedAtIsNullAndIdNot(String username, Long id);

    long countByDepartment_IdAndDeletedAtIsNull(Long departmentId);

    long countByRoleAndDeletedAtIsNull(Role role);

    /** 有効な管理者の行をロックして取得する（最後の管理者の判定、C-05）。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = :role and u.deletedAt is null")
    List<User> findActiveByRoleForUpdate(@Param("role") Role role);

    @Query("select u from User u join fetch u.department where u.deletedAt is null")
    List<User> findAllActiveWithDepartment();

    @Query("select u from User u join fetch u.department d where u.deletedAt is null and d.id = :departmentId")
    List<User> findActiveWithDepartmentByDepartmentId(@Param("departmentId") Long departmentId);

    /** 部署ごとの有効な人数（[部署ID, 人数]）。 */
    @Query("select u.department.id, count(u) from User u where u.deletedAt is null group by u.department.id")
    List<Object[]> countActiveGroupByDepartment();

    /** 認証失敗の回数を DB 側で加算する（並行な失敗でも加算が欠けない、C-06）。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.failedLoginCount = u.failedLoginCount + 1 "
            + "where u.username = :username and u.deletedAt is null")
    int incrementFailedLoginCount(@Param("username") String username);

    /** 連続失敗が上限に達していればロックする（失敗回数は0に戻し、解除後に数え直す）。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.lockedUntil = :until, u.failedLoginCount = 0 "
            + "where u.username = :username and u.deletedAt is null and u.failedLoginCount >= :max")
    int lockIfExceeded(@Param("username") String username, @Param("max") int max, @Param("until") Instant until);

    /** 認証成功時に失敗回数とロックを戻す。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.failedLoginCount = 0, u.lockedUntil = null "
            + "where u.id = :id and (u.failedLoginCount <> 0 or u.lockedUntil is not null)")
    int resetLoginFailures(@Param("id") Long id);
}
