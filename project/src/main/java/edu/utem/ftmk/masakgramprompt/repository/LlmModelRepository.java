package edu.utem.ftmk.masakgramprompt.repository;

import edu.utem.ftmk.masakgramprompt.model.LlmModel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public class LlmModelRepository {

    private final JdbcTemplate jdbc;

    public LlmModelRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private RowMapper<LlmModel> rowMapper() {
        return (rs, rowNum) -> {
            LlmModel m = new LlmModel();
            m.setModelId(rs.getInt("model_id"));
            m.setModelName(rs.getString("model_name"));
            m.setModelTag(rs.getString("model_tag"));
            m.setProvider(rs.getString("provider"));
            m.setDescription(rs.getString("description"));
            return m;
        };
    }

    public List<LlmModel> findAll() {
        return jdbc.query("SELECT * FROM llm_model", rowMapper());
    }

    public LlmModel findById(int modelId) {
        return jdbc.queryForObject(
            "SELECT * FROM llm_model WHERE model_id = ?",
            rowMapper(), modelId);
    }
}