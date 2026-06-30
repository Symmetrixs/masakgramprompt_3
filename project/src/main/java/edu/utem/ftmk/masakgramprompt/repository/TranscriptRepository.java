package edu.utem.ftmk.masakgramprompt.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * TranscriptRepository — JDBC access for the transcript table.
 *
 * Expanded from the original single-method version to support
 * the full dashboard transcript list and preview functionality.
 */
@Repository
public class TranscriptRepository {

    private final JdbcTemplate jdbc;

    public TranscriptRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns the absolute file path for a transcript.
     * Used by ExperimentController to read transcript text for LLM input.
     */
    public String getFilePath(int transcriptId) {
        return jdbc.queryForObject(
            "SELECT file_path FROM transcript WHERE transcript_id = ?",
            String.class, transcriptId);
    }

    /**
     * Returns all transcripts joined with reel data for the dashboard dropdown.
     * Ordered by transcript_id for consistent display.
     */
    public List<Map<String, Object>> findAllForDashboard() {
        String sql =
            "SELECT t.transcript_id, t.file_name, t.file_path, " +
            "r.reel_id, r.reel_id_instagram, r.reel_url, " +
            "r.identified_by_name, r.identified_by_matric " +
            "FROM transcript t " +
            "JOIN reel r ON t.reel_id = r.reel_id " +
            "ORDER BY t.transcript_id";
        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("transcriptId",    rs.getInt("transcript_id"));
            row.put("fileName",        rs.getString("file_name"));
            row.put("filePath",        rs.getString("file_path"));
            row.put("reelId",          rs.getInt("reel_id"));
            row.put("reelIdInstagram", rs.getString("reel_id_instagram"));
            row.put("reelUrl",         rs.getString("reel_url"));
            row.put("identifiedBy",    rs.getString("identified_by_name"));
            row.put("identifiedByMatric", rs.getString("identified_by_matric"));
            return row;
        });
    }

    /** Returns transcript count. */
    public int count() {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM transcript", Integer.class);
        return n == null ? 0 : n;
    }
}
