package org.example.budget;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public class CategoryRepository {
    record Rule(UUID id, UUID categoryId, String type, String value) {}

    private final JdbcClient jdbc;

    public CategoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void createStarterCategories(UUID user) {
        jdbc.sql("""
                INSERT INTO categories (user_id, name, category_type)
                SELECT :user, starter.name, 'EXPENSE'
                FROM (VALUES ('Продукты'), ('Покупки'), ('Кафе и рестораны'),
                             ('Транспорт'), ('Развлечения'), ('Здоровье')) AS starter(name)
                WHERE NOT EXISTS (
                    SELECT 1 FROM categories
                    WHERE is_active AND category_type = 'EXPENSE' AND (is_system OR user_id = :user)
                )
                """).param("user", user).update();
    }

    List<Category> expenseCategories(UUID user) {
        return jdbc.sql("""
                SELECT id, name FROM categories
                WHERE is_active AND category_type = 'EXPENSE' AND (is_system OR user_id = :user)
                ORDER BY name, id
                """).param("user", user)
                .query((rs, row) -> new Category(rs.getObject("id", UUID.class), rs.getString("name")))
                .list();
    }

    public boolean lockAvailable(UUID user, String type, Set<UUID> ids) {
        return jdbc.sql("""
                SELECT id FROM categories
                WHERE id IN (:ids) AND is_active AND category_type = :type
                  AND (is_system OR user_id = :user)
                ORDER BY id FOR SHARE
                """).param("ids", ids).param("type", type).param("user", user)
                .query(UUID.class).list().size() == ids.size();
    }

    List<Rule> activeRules(UUID user, String type) {
        return jdbc.sql("""
                SELECT r.id, r.category_id, r.match_type, r.match_value
                FROM transaction_classification_rules r
                JOIN categories c ON c.id = r.category_id AND c.category_type = :type
                WHERE r.user_id = :user AND r.is_active
                  AND r.match_type IN ('MERCHANT_EQUALS', 'MCC_EQUALS', 'DESCRIPTION_CONTAINS')
                ORDER BY CASE r.match_type
                    WHEN 'MERCHANT_EQUALS' THEN 1
                    WHEN 'MCC_EQUALS' THEN 2
                    ELSE 3 END, r.priority, r.id
                """).param("user", user).param("type", type)
                .query((rs, row) -> new Rule(rs.getObject("id", UUID.class),
                        rs.getObject("category_id", UUID.class), rs.getString("match_type"),
                        rs.getString("match_value"))).list();
    }
}
