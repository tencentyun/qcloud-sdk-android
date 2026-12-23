/*
 * Copyright (c) 2010-2020 Tencent Cloud. All rights reserved.
 *
 *  Permission is hereby granted, free of charge, to any person obtaining a copy
 *  of this software and associated documentation files (the "Software"), to deal
 *  in the Software without restriction, including without limitation the rights
 *  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 *  copies of the Software, and to permit persons to whom the Software is
 *  furnished to do so, subject to the following conditions:
 *
 *  The above copyright notice and this permission notice shall be included in all
 *  copies or substantial portions of the Software.
 *
 *  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 *  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 *  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 *  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 *  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 *  SOFTWARE.
 */

package com.tencent.cos.xml.model.object;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.tencent.cos.xml.CosXmlServiceConfig;
import com.tencent.cos.xml.CosXmlSimpleService;
import com.tencent.cos.xml.common.COSStorageClass;
import com.tencent.cos.xml.common.MetaDataDirective;
import com.tencent.cos.xml.core.TestConfig;
import com.tencent.cos.xml.core.TestConst;
import com.tencent.cos.xml.core.TestUtils;
import com.tencent.qcloud.core.auth.ShortTimeCredentialProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Express、Express Lite 与冷存储的真实 COS 集成测试。
 *
 * 注意：MAZ 只在 Express Lite 测试桶中开启，所有 MAZ 请求必须发往该桶。
 * 只有测试环境能够测试，流水线中不能，需要配置hosts
 */
// @RunWith(AndroidJUnit4.class)
public class StorageClassIntegrationTest {

    private static final byte[] DATA = new byte[1024];

    static {
        Arrays.fill(DATA, (byte) 1);
    }

    private CosXmlSimpleService expressService;
    private CosXmlSimpleService expressLiteService;
    private CosXmlSimpleService legacyService;
    private final List<PendingDelete> pendingDeletes = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        expressService = newService(
                TestConfig.NEW_COS_BUCKET_EXPRESS_REGION,
                TestConfig.NEW_COS_SECRET_ID,
                TestConfig.NEW_COS_SECRET_KEY);
        expressLiteService = newService(
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE_REGION,
                TestConfig.NEW_COS_SECRET_ID,
                TestConfig.NEW_COS_SECRET_KEY);
        legacyService = newService(
                TestConst.PERSIST_BUCKET_REGION,
                TestConfig.COS_SECRET_ID,
                TestConfig.COS_SECRET_KEY);
    }

    @After
    public void tearDown() {
        StringBuilder cleanupErrors = new StringBuilder();
        for (PendingDelete pending : pendingDeletes) {
            try {
                pending.service.deleteObject(new DeleteObjectRequest(pending.bucket, pending.key));
            } catch (Exception e) {
                appendCleanupError(cleanupErrors, pending.bucket, pending.key, e);
            }
        }
        if (cleanupErrors.length() > 0) {
            fail("测试对象清理失败：" + cleanupErrors);
        }
    }

    @Test
    public void testExpressUploadReadCopyAndModify() throws Exception {
        assertSimpleUploadReadCopyAndModify(
                expressService,
                TestConfig.NEW_COS_BUCKET_EXPRESS_REGION,
                TestConfig.NEW_COS_BUCKET_EXPRESS,
                COSStorageClass.EXPRESS,
                COSStorageClass.EXPRESS,
                COSStorageClass.STANDARD);
    }

    @Test
    public void testExpressOnMazBucketUploadReadCopyAndModify() throws Exception {
        assertSimpleUploadReadCopyAndModify(
                expressLiteService,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE_REGION,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE,
                COSStorageClass.EXPRESS,
                COSStorageClass.MAZ_EXPRESS,
                COSStorageClass.MAZ_STANDARD);
    }

    @Test
    public void testMazExpressUploadReadCopyAndModify() throws Exception {
        assertSimpleUploadReadCopyAndModify(
                expressLiteService,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE_REGION,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE,
                COSStorageClass.MAZ_EXPRESS,
                COSStorageClass.MAZ_EXPRESS,
                COSStorageClass.MAZ_STANDARD);
    }

    @Test
    public void testColdUploadReadCopyAndModify() throws Exception {
        assertSimpleUploadReadCopyAndModify(
                expressService,
                TestConfig.NEW_COS_BUCKET_EXPRESS_REGION,
                TestConfig.NEW_COS_BUCKET_EXPRESS,
                COSStorageClass.COLD,
                COSStorageClass.COLD,
                COSStorageClass.STANDARD);
    }

    @Test
    public void testMazColdUploadReadCopyAndModify() throws Exception {
        assertSimpleUploadReadCopyAndModify(
                expressLiteService,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE_REGION,
                TestConfig.NEW_COS_BUCKET_EXPRESS_LITE,
                COSStorageClass.MAZ_COLD,
                COSStorageClass.MAZ_COLD,
                COSStorageClass.MAZ_STANDARD);
    }

    @Test
    public void testLegacyBucketConvertsExpressToStandard() throws Exception {
        String key = newKey("legacy", COSStorageClass.EXPRESS);
        putObject(legacyService, TestConst.PERSIST_BUCKET, key,
                COSStorageClass.EXPRESS, DATA);
        assertObject(legacyService, TestConst.PERSIST_BUCKET, key,
                COSStorageClass.STANDARD, DATA);
    }

    private void assertSimpleUploadReadCopyAndModify(
            CosXmlSimpleService service,
            String region,
            String bucket,
            COSStorageClass storageClass,
            COSStorageClass expectedStorageClass,
            COSStorageClass modifiedStorageClass) throws Exception {
        String key = newKey("simple", storageClass);
        putObject(service, bucket, key, storageClass, DATA);
        assertObject(service, bucket, key, expectedStorageClass, DATA);

        String copyKey = key + "-copy";
        copyObject(service, region, bucket, key, copyKey, storageClass);
        pendingDeletes.add(new PendingDelete(service, bucket, copyKey));
        assertObject(service, bucket, copyKey, expectedStorageClass, DATA);

        copyObject(service, region, bucket, key, key, modifiedStorageClass);
        assertStorageClass(service, bucket, key, modifiedStorageClass);
        copyObject(service, region, bucket, key, key, storageClass);
        assertObject(service, bucket, key, expectedStorageClass, DATA);
    }

    private void putObject(
            CosXmlSimpleService service,
            String bucket,
            String key,
            COSStorageClass storageClass,
            byte[] data) throws Exception {
        checkStorageClassBucket(bucket, storageClass);
        PutObjectRequest request = new PutObjectRequest(bucket, key, data);
        request.setStroageClass(storageClass);
        service.putObject(request);
        pendingDeletes.add(new PendingDelete(service, bucket, key));
    }

    private void copyObject(
            CosXmlSimpleService service,
            String region,
            String bucket,
            String sourceKey,
            String targetKey,
            COSStorageClass storageClass) throws Exception {
        checkStorageClassBucket(bucket, storageClass);
        CopyObjectRequest.CopySourceStruct source = new CopyObjectRequest.CopySourceStruct(
                bucket, region, sourceKey);
        CopyObjectRequest request = new CopyObjectRequest(bucket, targetKey, source);
        request.setCopyMetaDataDirective(MetaDataDirective.REPLACED);
        request.setCosStorageClass(storageClass);
        service.copyObject(request);
    }

    private void assertObject(
            CosXmlSimpleService service,
            String bucket,
            String key,
            COSStorageClass storageClass,
            byte[] expectedData) throws Exception {
        assertStorageClass(service, bucket, key, storageClass);
        assertArrayEquals(expectedData, service.getObject(bucket, key));
    }

    private void assertStorageClass(
            CosXmlSimpleService service,
            String bucket,
            String key,
            COSStorageClass expectedStorageClass) throws Exception {
        HeadObjectResult result = service.headObject(new HeadObjectRequest(bucket, key));
        if (expectedStorageClass == COSStorageClass.STANDARD && result.cosStorageClass == null) {
            return;
        }
        assertEquals(expectedStorageClass.getStorageClass(), result.cosStorageClass);
    }

    private void checkStorageClassBucket(String bucket, COSStorageClass storageClass) {
        if (storageClass.name().startsWith("MAZ_")) {
            assertEquals("MAZ 请求只能发往 Express Lite 测试桶",
                    TestConfig.NEW_COS_BUCKET_EXPRESS_LITE, bucket);
        }
    }

    private String newKey(String operation, COSStorageClass storageClass) {
        return String.format(Locale.ROOT, "android-sdk-storage-class/%s-%s-%s",
                operation,
                storageClass.getStorageClass().toLowerCase(Locale.ROOT),
                UUID.randomUUID().toString());
    }

    private CosXmlSimpleService newService(String region, String secretId, String secretKey) {
        CosXmlServiceConfig config = new CosXmlServiceConfig.Builder()
                .isHttps(true)
                .setConnectionTimeout(10000)
                .setSocketTimeout(30000)
                .setRegion(region)
                .builder();
        return new CosXmlSimpleService(TestUtils.getContext(), config,
                new ShortTimeCredentialProvider(secretId, secretKey, 60000));
    }

    private void appendCleanupError(
            StringBuilder errors, String bucket, String key, Exception exception) {
        errors.append(bucket).append('/').append(key).append(": ")
                .append(exception.getMessage()).append(';');
    }

    private static class PendingDelete {
        final CosXmlSimpleService service;
        final String bucket;
        final String key;

        PendingDelete(CosXmlSimpleService service, String bucket, String key) {
            this.service = service;
            this.bucket = bucket;
            this.key = key;
        }
    }
}
