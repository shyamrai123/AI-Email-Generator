package com.emailservice.config;

import lombok.Getter;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.util.concurrent.TimeUnit;

@Getter
@Configuration
public class LlmClientConfig {

    @Value("${groq.api.key}")
    private String groqApiKey;

    @Value("${groq.base.url}")
    private String groqBaseUrl;

    @Value("${groq.model}")
    private String groqModel;

    @Value("${groq.timeout.seconds:30}")
    private int timeoutSeconds;

    @Value("${groq.retry.max:2}")
    private int maxRetries;

    @Value("${huggingface.api.key}")
    private String hfApiKey;

    @Value("${huggingface.base.url}")
    private String hfBaseUrl;

    @Value("${huggingface.model}")
    private String hfModel;

    @Value("${pinecone.api.key}")
    private String pineconeApiKey;

    @Value("${pinecone.index.host}")
    private String pineconeIndexHost;

    @Value("${pinecone.top.k:5}")
    private int pineconeTopK;

    @Bean(name = "groqRestTemplate")
    public RestTemplate groqRestTemplate() {
        return buildRestTemplate(timeoutSeconds);
    }

    @Bean(name = "hfRestTemplate")
    public RestTemplate hfRestTemplate() {
        return buildRestTemplate(30);
    }

    @Bean(name = "pineconeRestTemplate")
    public RestTemplate pineconeRestTemplate() {
        return buildRestTemplate(15);
    }

    private RestTemplate buildRestTemplate(int timeoutSec) {
        int ms = timeoutSec * 1000;

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(ms, TimeUnit.MILLISECONDS)
                .setResponseTimeout(ms, TimeUnit.MILLISECONDS)
                .build();

        PoolingHttpClientConnectionManager connectionManager =
                new PoolingHttpClientConnectionManager();
        connectionManager.setMaxTotal(50);
        connectionManager.setDefaultMaxPerRoute(20);

        CloseableHttpClient httpClient = HttpClients.custom()
                .setDefaultRequestConfig(requestConfig)
                .setConnectionManager(connectionManager)
                .build();

        HttpComponentsClientHttpRequestFactory factory =
                new HttpComponentsClientHttpRequestFactory(httpClient);

        return new RestTemplate(factory);
    }
}
