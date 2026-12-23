# COS Android SDK 发布到 Maven Central

本文档描述如何使用 `installCosXmlToMavenCentral.sh` 发布 COS Android SDK。脚本会自动构建并上传四种产物，最后仍由发布人在 Sonatype Central Portal 中人工确认并点击 `Publish`。

## 1. 发布产物

脚本根据 `defaultPublishConfig` 和 `includeBeacon` 的组合，依次发布以下四种 SDK：

| 顺序 | Maven artifactId | cosPublishConfig | cosIncludeBeacon |
| --- | --- | --- | --- |
| 1 | `cos-android` | `normalRelease` | `true` |
| 2 | `cos-android-nobeacon` | `normalRelease` | `false` |
| 3 | `cos-android-lite` | `slimRelease` | `true` |
| 4 | `cos-android-lite-nobeacon` | `slimRelease` | `false` |

以上产物使用 `com.qcloud.cos` 作为 groupId，版本号自动读取 `version.gradle` 中的 `cosSdkVersionName`。

无需再手动修改 `cos-android/build.gradle`。脚本通过以下 Gradle 属性切换变体：

```text
-PcosPublishConfig=normalRelease|slimRelease
-PcosIncludeBeacon=true|false
```

## 2. 发布前准备

### 2.1 构建环境

- 安装 JDK 8。脚本优先检查当前 `JAVA_HOME`，版本不符或未设置时，通过 macOS 的 `/usr/libexec/java_home` 自动查找 JDK 8。
- 配置 Android SDK，并确保项目 `local.properties` 中的 `sdk.dir` 正确。
- 确保 GPG 签名配置可用。签名所需密钥和密码应保存在本机 Gradle 配置或安全的环境变量中，不要提交到仓库。

### 2.2 Sonatype 凭证

脚本按以下优先级读取 Central Portal User Token：

1. `SONATYPE_USERNAME` 和 `SONATYPE_PASSWORD` 环境变量。
2. `${GRADLE_USER_HOME:-~/.gradle}/gradle.properties` 中的 `ossrhUsername` 和 `ossrhPassword`。

默认全局配置示例，仅展示键名：

```properties
ossrhUsername=<Central Portal User Token 用户名>
ossrhPassword=<Central Portal User Token 密码>
```

如果环境变量和全局 Gradle 配置同时存在，以环境变量为准。若希望使用全局 Gradle 配置，可先清除当前 shell 中的覆盖值：

```bash
unset SONATYPE_USERNAME SONATYPE_PASSWORD
```

不要将真实用户名、密码或 Base64 Token 写入脚本、文档或 Git 仓库。

### 2.3 网络要求

Gradle 上传与最后的 Portal API 请求必须使用**同一出口 IP**。发布过程中不要切换代理、VPN 或网络，否则 Portal 可能无法找到刚上传的 default repository。

## 3. 发布步骤

进入项目目录：

```bash
cd /Users/jordanqin/qcloud-sdk-android-woa/QCloudCosXml
```

### 3.1 检查发布计划

```bash
./installCosXmlToMavenCentral.sh --dry-run
```

该命令只显示版本、namespace、deployment 名称和四种产物的发布顺序，不执行构建或上传。

发布前应确认：

- `version.gradle` 中的版本号已经更新，且不是已经发布的版本。
- 本次需求代码和测试均已通过。
- 四种 artifactId 与预期一致。
- 是否需要同时发布 `foundation` 或 `cos-android-base`。

### 3.2 只发布四种 COS SDK

```bash
./installCosXmlToMavenCentral.sh --publish
```

该命令会针对每种组合依次执行：

```text
:cos-android:clean
:cos-android:assemble
:cos-android:publishMavenPublicationToMavenRepository
```

所有产物上传后，脚本默认等待 180 秒，然后调用：

```text
POST https://ossrh-staging-api.central.sonatype.com/manual/upload/defaultRepository/com.qcloud.cos
```

请求使用 `publishing_type=user_managed`，默认 deployment 名称为 `cos-android`。因此该步骤只会将产物送到 Central Portal，不会自动发布到 Maven Central。

### 3.3 同时发布依赖模块

如果本次也修改并需要发布 `foundation`：

```bash
PUBLISH_FOUNDATION=1 ./installCosXmlToMavenCentral.sh --publish
```

如果需要发布 `cos-android-base`：

```bash
PUBLISH_COS_ANDROID_BASE=1 ./installCosXmlToMavenCentral.sh --publish
```

如果两个依赖都需要发布：

```bash
PUBLISH_FOUNDATION=1 PUBLISH_COS_ANDROID_BASE=1 \
./installCosXmlToMavenCentral.sh --publish
```

依赖模块会先于四种 COS SDK 上传，并通过最后一次 default repository API 请求一起送入 Portal。

### 3.4 在 Central Portal 人工确认

脚本提示 Portal 上传成功后，打开：

https://central.sonatype.com/publishing

找到名为 `cos-android` 的 deployment，检查：

- 是否包含本次四种 COS SDK。
- 版本号是否正确。
- AAR、POM、sources、javadoc 和签名文件是否完整。
- 如果同时发布了依赖，对应依赖产物是否也包含在内。

确认无误后点击 `Publish`。如果检查发现异常，应点击 `Drop`，不要发布错误产物。

### 3.5 检查 Maven Central 同步结果

Portal 发布完成并等待同步后，执行：

```bash
./installCosXmlToMavenCentral.sh --check
```

脚本会检查当前 `version.gradle` 对应的四个 AAR 是否可访问。四个产物全部显示“已发布”即表示同步完成。

也可以打开 Central 搜索页面复核：

https://central.sonatype.com/search?smo=true&q=com.qcloud.cos

## 4. 可选参数

| 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `PUBLISH_FOUNDATION` | `0` | 设置为 `1` 时先发布 `foundation` |
| `PUBLISH_COS_ANDROID_BASE` | `0` | 设置为 `1` 时先发布 `cos-android-base` |
| `JAVA_HOME` | 自动探测 | 指定 JDK 8 路径 |
| `SONATYPE_NAMESPACE` | `com.qcloud.cos` | Sonatype namespace |
| `SONATYPE_DEPLOYMENT_NAME` | `cos-android` | Portal deployment 名称 |
| `SONATYPE_UPLOAD_DELAY_SECONDS` | `180` | 文件上传后首次 Portal 请求前的等待时间 |
| `SONATYPE_UPLOAD_RETRIES` | `5` | Portal 请求最大尝试次数 |
| `SONATYPE_RETRY_INTERVAL_SECONDS` | `30` | Portal 请求失败后的重试间隔 |
| `COS_SDK_VERSION` | 读取 `version.gradle` | 覆盖发布计划或结果检查使用的版本号 |

例如，将首次等待时间改为 300 秒：

```bash
SONATYPE_UPLOAD_DELAY_SECONDS=300 ./installCosXmlToMavenCentral.sh --publish
```

## 5. 常见问题

### Gradle/Groovy 初始化失败

如果出现 `Could not initialize class org.codehaus.groovy...`，通常是使用了高版本 JDK。直接通过发布脚本执行，它会自动选择 JDK 8；也可以先手动指定：

```bash
export JAVA_HOME=/Users/jordanqin/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
```

### Portal 请求返回 401

检查 Central Portal User Token 是否有效，以及环境变量是否覆盖了全局 Gradle 配置。不要继续使用旧 OSSRH Token 替代 Portal Token。

### Portal 中看不到 deployment

重点检查：

- 所有 Gradle 上传任务是否成功。
- default repository API 是否成功返回 HTTP 200。
- 上传与 API 请求是否使用同一出口 IP。
- namespace 是否为 `com.qcloud.cos`。
- 是否上传后等待时间过短，可适当增加 `SONATYPE_UPLOAD_DELAY_SECONDS`。

### `--check` 暂时找不到产物

Portal 点击 `Publish` 后仍需要经过校验和中央库同步。先确认 deployment 状态，再稍后重试：

```bash
./installCosXmlToMavenCentral.sh --check
```

## 6. 安全注意事项

- `--dry-run` 不上传；`--publish` 会执行真实上传，执行前必须核对版本。
- Portal 的最后 `Publish` 必须人工检查后再操作。
- 不在命令行参数、Git 提交或文档中保存明文密码。
- 发布完成后不要修改同一个版本号下的产物；如需变更，应升级版本并重新发布。
