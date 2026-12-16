package ru.practicum.analyzer.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.analyzer.model.UserAction;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserActionRepository extends JpaRepository<UserAction, Long> {

    Optional<UserAction> findByUserIdAndEventId(Long userId, Long eventId);

    List<UserAction> findAllByUserId(Long userId);

    List<UserAction> findAllByUserIdOrderByTimestampDesc(Long userId, Pageable pageable);

    @Query("SELECT ua.eventId, COALESCE(SUM(ua.weight), 0.0) " +
            "FROM UserAction ua " +
            "WHERE ua.eventId IN :eventIds " +
            "GROUP BY ua.eventId")
    List<Object[]> findWeightSumsByEventIds(@Param("eventIds") Collection<Long> eventIds);
}