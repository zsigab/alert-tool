package com.zsigab.alerttool.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the scheduler for all jobs. It is always active, also if the ingest job is off. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
