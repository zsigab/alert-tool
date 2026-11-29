package com.zsigab.alerttool.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.service.ingest.IngestScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.core.annotation.AnnotationUtils;

class SchedulingConfigTest {

    @Configuration
    static class Empty {
        @Bean
        String marker() {
            return "x";
        }
    }

    @Test
    void schedulingIsOnWhenIngestIsDisabled() {
        new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class, Empty.class)
            .withPropertyValues("alerttool.ingest.enabled=false")
            .run(context -> assertThat(context).hasSingleBean(ScheduledAnnotationBeanPostProcessor.class));
    }

    @Test
    void ingestSchedulerDoesNotCarryEnableScheduling() {
        assertThat(AnnotationUtils.findAnnotation(IngestScheduler.class, EnableScheduling.class)).isNull();
    }
}
