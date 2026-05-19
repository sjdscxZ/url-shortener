package com.sjdscxz.shortener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.data.redis.host=localhost",
        "spring.data.redis.port=1"
})
class UrlShortenerTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @MockBean StringRedisTemplate redis;

    private ObjectNode req(String url, String slug) {
        ObjectNode n = mapper.createObjectNode().put("url", url);
        if (slug != null) n.put("slug", slug);
        return n;
    }

    @Test
    void createRandomSlugReturnsAssignedSlug() throws Exception {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        mvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req("https://example.com/long-path", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").exists())
                .andExpect(jsonPath("$.target").value("https://example.com/long-path"));
    }

    @Test
    void duplicateCustomSlugReturns409() throws Exception {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        mvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req("https://example.com", "foo"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req("https://other.com", "foo"))))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidCustomSlugRejected() throws Exception {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        mvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req("https://example.com", "BAD-Slug!"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownSlugReturns404() throws Exception {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenReturn(null);

        mvc.perform(get("/xyz123"))
                .andExpect(status().isNotFound());
    }

    @Test
    void statsReturnsClickCount() throws Exception {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        mvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req("https://example.com", "stat99"))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/urls/stat99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clicks").value(0));
    }
}
