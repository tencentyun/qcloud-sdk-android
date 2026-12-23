#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
cd "$ROOT_DIR"

NAMESPACE=${SONATYPE_NAMESPACE:-com.qcloud.cos}
DEPLOYMENT_NAME=${SONATYPE_DEPLOYMENT_NAME:-cos-android}
UPLOAD_DELAY_SECONDS=${SONATYPE_UPLOAD_DELAY_SECONDS:-180}
UPLOAD_RETRIES=${SONATYPE_UPLOAD_RETRIES:-5}
RETRY_INTERVAL_SECONDS=${SONATYPE_RETRY_INTERVAL_SECONDS:-30}
ARTIFACTS=(cos-android cos-android-nobeacon cos-android-lite cos-android-lite-nobeacon)

usage() {
    cat <<'EOF'
用法：
  ./installCosXmlToMavenCentral.sh --dry-run   查看发布计划，不构建、不上传
  ./installCosXmlToMavenCentral.sh --publish   构建并上传四种 SDK，然后上传到 Sonatype Portal
  ./installCosXmlToMavenCentral.sh --check     检查四种 SDK 是否已同步到 Maven Central

Sonatype 凭证：
  默认自动读取 ${GRADLE_USER_HOME:-~/.gradle}/gradle.properties 中的 ossrhUsername 和 ossrhPassword。
  也可通过 SONATYPE_USERNAME、SONATYPE_PASSWORD 环境变量覆盖。

可选环境变量：
  PUBLISH_FOUNDATION=1              同时发布 foundation
  PUBLISH_COS_ANDROID_BASE=1        同时发布 cos-android-base
  JAVA_HOME                         JDK 8 路径；未设置或版本不符时自动探测
  SONATYPE_DEPLOYMENT_NAME          Portal deployment 名称，默认 cos-android
  SONATYPE_UPLOAD_DELAY_SECONDS     上传结束后首次请求前的等待秒数，默认 180
  SONATYPE_UPLOAD_RETRIES           Portal 上传请求最大尝试次数，默认 5
  SONATYPE_RETRY_INTERVAL_SECONDS   失败重试间隔秒数，默认 30
  COS_SDK_VERSION                   默认从 version.gradle 读取 cosSdkVersionName
EOF
}

read_sdk_version() {
    if [[ -z "${COS_SDK_VERSION:-}" ]]; then
        COS_SDK_VERSION=$(sed -n "s/.*cosSdkVersionName = '\([^']*\)'.*/\1/p" version.gradle)
    fi
    if [[ -z "$COS_SDK_VERSION" ]]; then
        echo "无法从 version.gradle 读取 cosSdkVersionName" >&2
        exit 1
    fi
}

print_plan() {
    read_sdk_version
    echo "SDK 版本：${COS_SDK_VERSION}"
    echo "Sonatype namespace：${NAMESPACE}"
    echo "Portal deployment：${DEPLOYMENT_NAME}"
    echo "发布顺序："
    echo "  1. cos-android                 normalRelease, includeBeacon=true"
    echo "  2. cos-android-nobeacon        normalRelease, includeBeacon=false"
    echo "  3. cos-android-lite            slimRelease,   includeBeacon=true"
    echo "  4. cos-android-lite-nobeacon   slimRelease,   includeBeacon=false"
    if [[ "${PUBLISH_FOUNDATION:-0}" == "1" ]]; then
        echo "前置发布：foundation"
    fi
    if [[ "${PUBLISH_COS_ANDROID_BASE:-0}" == "1" ]]; then
        echo "前置发布：cos-android-base"
    fi
}

load_sonatype_credentials() {
    if [[ -n "${SONATYPE_USERNAME:-}" && -n "${SONATYPE_PASSWORD:-}" ]]; then
        return 0
    fi

    local properties_file="${GRADLE_USER_HOME:-$HOME/.gradle}/gradle.properties"
    if [[ ! -f "$properties_file" ]]; then
        return 0
    fi

    local line key value
    while IFS= read -r line || [[ -n "$line" ]]; do
        line=${line%$'\r'}
        if [[ "$line" =~ ^[[:space:]]*(#|!) ]]; then
            continue
        fi
        if [[ "$line" =~ ^[[:space:]]*([^:=[:space:]]+)[[:space:]]*[:=][[:space:]]*(.*)$ ]]; then
            key=${BASH_REMATCH[1]}
            value=${BASH_REMATCH[2]}
            case "$key" in
                ossrhUsername)
                    SONATYPE_USERNAME=${SONATYPE_USERNAME:-$value}
                    ;;
                ossrhPassword)
                    SONATYPE_PASSWORD=${SONATYPE_PASSWORD:-$value}
                    ;;
            esac
        fi
    done < "$properties_file"
}

configure_java_home() {
    if [[ -n "${JAVA_HOME:-}" ]] && "$JAVA_HOME/bin/java" -version 2>&1 | grep -q 'version "1.8.'; then
        :
    elif [[ -x /usr/libexec/java_home ]]; then
        JAVA_HOME=$(/usr/libexec/java_home -v 1.8 2>/dev/null) || {
            echo "未找到 JDK 8，请安装后设置 JAVA_HOME" >&2
            exit 1
        }
    else
        echo "请安装 JDK 8 并设置 JAVA_HOME" >&2
        exit 1
    fi
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
}

run_gradle() {
    ./gradlew -Dorg.gradle.java.home="$JAVA_HOME" --no-daemon "$@"
}

publish_module() {
    local module=$1
    echo "========== 发布依赖模块：${module} =========="
    run_gradle ":${module}:clean"
    run_gradle ":${module}:assemble"
    run_gradle ":${module}:publishMavenPublicationToMavenRepository"
}

publish_cos_android() {
    local publish_config=$1
    local include_beacon=$2
    local artifact_id=$3
    local properties=("-PcosPublishConfig=${publish_config}" "-PcosIncludeBeacon=${include_beacon}")

    echo "========== 发布 ${artifact_id} =========="
    run_gradle "${properties[@]}" :cos-android:clean
    run_gradle "${properties[@]}" :cos-android:assemble
    run_gradle "${properties[@]}" :cos-android:publishMavenPublicationToMavenRepository
}

upload_to_portal() {
    local token
    token=$(printf '%s:%s' "$SONATYPE_USERNAME" "$SONATYPE_PASSWORD" | base64 | tr -d '\r\n')

    echo "等待 ${UPLOAD_DELAY_SECONDS} 秒，让 Sonatype 接收完全部文件"
    sleep "$UPLOAD_DELAY_SECONDS"

    local attempt=1
    local response http_code response_body
    while (( attempt <= UPLOAD_RETRIES )); do
        echo "上传 default repository 到 Portal（第 ${attempt}/${UPLOAD_RETRIES} 次）"
        if response=$(curl -sS -X POST \
                -H "Authorization: Bearer ${token}" \
                -H 'Accept: */*' \
                -d '' \
                -w $'\n%{http_code}' \
                "https://ossrh-staging-api.central.sonatype.com/manual/upload/defaultRepository/${NAMESPACE}?publishing_type=user_managed&deployment_name=${DEPLOYMENT_NAME}"); then
            http_code=${response##*$'\n'}
            response_body=${response%$'\n'*}
            if [[ "$http_code" == "200" ]]; then
                echo "Portal 上传成功。请打开 https://central.sonatype.com/publishing 检查并点击 Publish"
                return 0
            fi
            echo "Portal 返回 HTTP ${http_code}：${response_body}" >&2
            if [[ "$http_code" == "401" ]]; then
                echo "认证失败，请检查 Central Portal User Token" >&2
                return 1
            fi
        else
            echo "Portal 请求网络失败" >&2
        fi

        if (( attempt < UPLOAD_RETRIES )); then
            sleep "$RETRY_INTERVAL_SECONDS"
        fi
        (( attempt += 1 ))
    done

    echo "Portal 上传失败。请检查同一出口 IP、上传状态和 deployment 名称后重试" >&2
    return 1
}

check_maven_central() {
    read_sdk_version
    local artifact_id url http_code
    local failed=0
    for artifact_id in "${ARTIFACTS[@]}"; do
        url="https://repo1.maven.org/maven2/com/qcloud/cos/${artifact_id}/${COS_SDK_VERSION}/${artifact_id}-${COS_SDK_VERSION}.aar"
        http_code=$(curl -sS -o /dev/null -w '%{http_code}' --head "$url") || http_code=000
        if [[ "$http_code" == "200" ]]; then
            echo "已发布：${artifact_id}:${COS_SDK_VERSION}"
        else
            echo "未找到：${artifact_id}:${COS_SDK_VERSION}（HTTP ${http_code}）" >&2
            failed=1
        fi
    done
    echo "搜索页面：https://central.sonatype.com/search?smo=true&q=com.qcloud.cos"
    return "$failed"
}

case "${1:-}" in
    --dry-run)
        print_plan
        ;;
    --publish)
        print_plan
        load_sonatype_credentials
        configure_java_home
        : "${SONATYPE_USERNAME:?请设置 SONATYPE_USERNAME，或在 Gradle gradle.properties 中配置 ossrhUsername}"
        : "${SONATYPE_PASSWORD:?请设置 SONATYPE_PASSWORD，或在 Gradle gradle.properties 中配置 ossrhPassword}"
        export ORG_GRADLE_PROJECT_ossrhUsername="$SONATYPE_USERNAME"
        export ORG_GRADLE_PROJECT_ossrhPassword="$SONATYPE_PASSWORD"

        if [[ "${PUBLISH_FOUNDATION:-0}" == "1" ]]; then
            publish_module foundation
        fi
        if [[ "${PUBLISH_COS_ANDROID_BASE:-0}" == "1" ]]; then
            publish_module cos-android-base
        fi

        publish_cos_android normalRelease true cos-android
        publish_cos_android normalRelease false cos-android-nobeacon
        publish_cos_android slimRelease true cos-android-lite
        publish_cos_android slimRelease false cos-android-lite-nobeacon
        upload_to_portal
        ;;
    --check)
        check_maven_central
        ;;
    *)
        usage
        ;;
esac

