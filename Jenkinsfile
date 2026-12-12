pipeline {
    agent none
    environment {
        PLUGIN_NAME = 'com.cdsoftware.attendance'
        IDEMPIERE_VERSION = '13.0.0'
    }
    stages {
        stage('Init') {
            agent any
            steps {
                script {
                    currentBuild.description = "${env.PLUGIN_NAME}-${env.IDEMPIERE_VERSION}.${env.BUILD_NUMBER}"
                }
            }
        }
        stage('Compile') {
            agent {
                docker {
                    // Official release-13 source, JDK 17, linux/amd64. See README.md.
                    image 'idempiereofficial/idempiere:source-release-13.0@sha256:9ecd5a58f5e776b2d2a4f27c210aedd9d730fd306af27f9664f6b5dbb91ca80a'
                    args "-u root:root ${env.IDEMPIERE_M2_CACHE_MOUNT ?: ''}"
                }
            }
            environment {
                MAVEN_ARGS = '-Drevision=13.0.0-SNAPSHOT -DskipTests=false'
            }
            steps {
                dir('target-platform') {
                    deleteDir()
                    checkout scmGit(
                        branches: [[name: '058167d5491be16288e1431ea58758bd35244a22']],
                        userRemoteConfigs: [[url: 'https://github.com/ingeint/idempiere-target-platform-plugin.git']]
                    )
                    sh '''
set -eu
test -f "$IDEMPIERE_REPOSITORY/org.idempiere.parent/pom.xml"
test -d "$IDEMPIERE_REPOSITORY/org.idempiere.p2/target/repository/plugins"
deps="$(pwd -P)/attendance-deps"
mkdir -p "$deps"
base='https://jenkins.primware.net/job/Public/job'

download() {
    wget --quiet --timeout=30 --tries=3 -O "$deps/$2" "$base/$1"
    printf '%s  %s\\n' "$3" "$deps/$2" | sha256sum -c -
}

download 'Plugin%20Base%20(com.cdsoftware.base)/job/12.0.0/4/artifact/release/com.cdsoftware.base-12.0.0-5ca91c1-b4.jar' com.cdsoftware.base.jar 690a07041263ead125d73d85dcacf56905a7226daf66b48db633dfa335cf1427
download 'Plugin%20Detailed%20Names%20y%20Whitholdings%20(globalqss-idempiere-lco)/job/12.0.0/6/artifact/target/org.globalqss.idempiere.LCO.detailednames%3Bsingleton%3A%3Dtrue-12.0.0.6.jar' org.globalqss.idempiere.LCO.detailednames.jar d81164f59d45cddf55b4b50538d0f9410b999a7fb53637ea506d31829597ca99
download 'com.ghintech.location/job/12.0.0/15/artifact/target/com.cdsoftware.location-12.0.0.15.jar' com.cdsoftware.location.jar a65c8bd1ef79f03cb230149be12b23c7c8f8d5cb9022f14da97eba38d0ccb1b6
download 'Plugin%20Planilla%20(com.cdsoftware.lirion.payroll)/job/13.0.0/2/artifact/target/com.cdsoftware.payroll-13.0.0.2.jar' com.cdsoftware.payroll.jar f6b820b1949971d6a5932643638b32a8c5c3592bef09f6f88e8769546deba1bb
download 'com.cdsoftware.pluginconfig/job/12.0.0/29/artifact/target/com.cdsoftware.pluginconfig-12.0.0.29.jar' com.cdsoftware.pluginconfig.jar f810648da9c109b9e2282cc0269fa5c58c15a29479c546417dd3e496a953715c

template=template/target-platform-template.xml
test "$(grep -c '<locations>' "$template")" -eq 1
awk -v p="$deps" '
    { print }
    /<locations>/ {
        gsub(/&/, "\\\\&amp;", p)
        gsub(/</, "\\\\&lt;", p)
        gsub(/"/, "\\\\&quot;", p)
        printf "        <location path=\\"%s\\" type=\\"Directory\\"/>\\n", p
    }
' "$template" > "$template.tmp"
mv "$template.tmp" "$template"
./plugin-builder build "../$PLUGIN_NAME" "../$PLUGIN_NAME.test"
'''
                    archiveArtifacts artifacts: "target/${env.PLUGIN_NAME}-${env.IDEMPIERE_VERSION}.${env.BUILD_NUMBER}.jar",
                        fingerprint: true
                }
            }
            post {
                always {
                    junit testResults: 'com.cdsoftware.attendance.test/target/surefire-reports/TEST-*.xml',
                        allowEmptyResults: true
                }
            }
        }
        stage('Archive Readme') {
            agent {
                docker { image 'python:3.9-alpine' }
            }
            steps {
                sh '''python3 - <<'PY'
from pathlib import Path
from html import escape
parts = []
code = False
listing = False
for line in Path('README.md').read_text(encoding='utf-8').splitlines():
    if line.startswith('```'):
        if listing:
            parts.append('</ul>')
            listing = False
        parts.append('</pre>' if code else '<pre>')
        code = not code
    elif code:
        parts.append(escape(line))
    else:
        if listing and not line.startswith('- '):
            parts.append('</ul>')
            listing = False
        if line.startswith('- '):
            if not listing:
                parts.append('<ul>')
                listing = True
            parts.append('<li>' + escape(line[2:]) + '</li>')
        elif line.startswith('#') and ' ' in line:
            marker, title = line.split(' ', 1)
            level = min(len(marker), 6)
            parts.append('<h' + str(level) + '>' + escape(title) + '</h' + str(level) + '>')
        elif line.strip():
            parts.append('<p>' + escape(line) + '</p>')
if listing:
    parts.append('</ul>')
if code:
    parts.append('</pre>')
style = 'body{background:#0b0f19;color:#e5e7eb;font:16px Arial;line-height:1.65;max-width:960px;margin:48px auto;padding:32px}h1,h2,h3{color:#a5b4fc}pre{background:#111827;padding:20px;overflow:auto;white-space:pre-wrap}li{margin:8px 0}'
Path('readme.html').write_text('<!doctype html><html lang="en"><meta charset="utf-8"><title>Plugin README</title><style>' + style + '</style><main>' + chr(10).join(parts) + '</main></html>', encoding='utf-8')
PY'''
                archiveArtifacts artifacts: 'readme.html', fingerprint: true
                publishHTML(target: [allowMissing: false, alwaysLinkToLastBuild: true,
                    keepAll: true, reportDir: '.', reportFiles: 'readme.html', reportName: 'Project README'])
            }
        }
    }
}
