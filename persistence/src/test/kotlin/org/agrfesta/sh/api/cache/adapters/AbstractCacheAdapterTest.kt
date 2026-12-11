package org.agrfesta.sh.api.cache.adapters

import org.agrfesta.sh.api.TestContainersConfig
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.data.redis.core.StringRedisTemplate
import tools.jackson.core.StreamWriteFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.jacksonMapperBuilder

@DataRedisTest
@Import(
    TestContainersConfig::class,
    AbstractCacheAdapterTest.JacksonTestConfig::class,
    RedisCache::class,
    SensorsCurrentReadingsCacheAdapter::class,
    DeviceBatteryCacheAdapter::class
)
abstract class AbstractCacheAdapterTest {

    @TestConfiguration
    class JacksonTestConfig {
        @Bean fun jsonMapper(): JsonMapper = jacksonMapperBuilder()
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build()
    }

    @Autowired
    private lateinit var stringRedisTemplate: StringRedisTemplate

    @BeforeEach
    fun cleanRedis() {
        stringRedisTemplate.connectionFactory?.connection?.serverCommands()?.flushDb()
    }
}
