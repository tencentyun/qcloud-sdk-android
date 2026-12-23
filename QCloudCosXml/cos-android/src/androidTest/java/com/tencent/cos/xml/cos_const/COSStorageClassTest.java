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

package com.tencent.cos.xml.cos_const;

import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.tencent.cos.xml.common.COSRequestHeaderKey;
import com.tencent.cos.xml.common.COSStorageClass;
import com.tencent.cos.xml.model.object.CopyObjectRequest;
import com.tencent.cos.xml.model.object.InitMultipartUploadRequest;
import com.tencent.cos.xml.model.object.PutObjectRequest;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Created by bradyxiao on 2018/3/14.
 */
@RunWith(AndroidJUnit4.class)
public class COSStorageClassTest {

    private static final COSStorageClass[] EXPRESS_AND_COLD_CLASSES = {
            COSStorageClass.EXPRESS,
            COSStorageClass.MAZ_EXPRESS,
            COSStorageClass.EXPRESS_LITE,
            COSStorageClass.MAZ_EXPRESS_LITE,
            COSStorageClass.COLD,
            COSStorageClass.MAZ_COLD
    };

    @Test
    public void test() throws Exception{
        Assert.assertEquals(COSStorageClass.STANDARD, COSStorageClass.fromString("Standard"));
        assertEquals(COSStorageClass.STANDARD_IA, COSStorageClass.fromString("Standard_IA"));
        Assert.assertNull(COSStorageClass.fromString("test"));
    }

    @Test
    public void testExpressAndColdStorageClasses() {
        for (COSStorageClass storageClass : EXPRESS_AND_COLD_CLASSES) {
            assertEquals(storageClass, COSStorageClass.fromString(storageClass.getStorageClass()));
            assertEquals(storageClass,
                    COSStorageClass.fromString(storageClass.getStorageClass().toLowerCase()));
        }
    }

    @Test
    public void testExpressAndColdStorageClassHeaders() {
        for (COSStorageClass storageClass : EXPRESS_AND_COLD_CLASSES) {
            PutObjectRequest putObjectRequest = new PutObjectRequest(
                    "bucket-1250000000", "object", new byte[0]);
            putObjectRequest.setStroageClass(storageClass);
            assertEquals(java.util.Collections.singletonList(storageClass.getStorageClass()),
                    putObjectRequest.getRequestHeaders().get(
                            COSRequestHeaderKey.X_COS_STORAGE_CLASS_));

            InitMultipartUploadRequest initMultipartUploadRequest = new InitMultipartUploadRequest(
                    "bucket-1250000000", "object");
            initMultipartUploadRequest.setStroageClass(storageClass);
            assertEquals(java.util.Collections.singletonList(storageClass.getStorageClass()),
                    initMultipartUploadRequest.getRequestHeaders().get(
                            COSRequestHeaderKey.X_COS_STORAGE_CLASS_));

            CopyObjectRequest copyObjectRequest = new CopyObjectRequest(
                    "bucket-1250000000", "destination", null);
            copyObjectRequest.setCosStorageClass(storageClass);
            assertEquals(java.util.Collections.singletonList(storageClass.getStorageClass()),
                    copyObjectRequest.getRequestHeaders().get(
                            COSRequestHeaderKey.X_COS_STORAGE_CLASS_));
        }
    }
}