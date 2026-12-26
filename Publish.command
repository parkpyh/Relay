#!/bin/bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"
repo=parkpyh/Relay
remote="https://github.com/$repo.git"
vault="$HOME/.relay-beta/parkpyh-Relay"
fail(){ echo "$1" >&2; exit 1; }
if ! command -v gh >/dev/null; then
 command -v brew >/dev/null || fail "GitHub CLI 설치 후 다시 실행하세요. https://cli.github.com/"
 brew install gh
fi
git --version >/dev/null || fail "Mac 명령줄 개발 도구 설치 후 다시 실행하세요."
if ! gh auth status --hostname github.com >/dev/null 2>&1; then
 gh auth login -h github.com -p https -w -s workflow
fi
[ "$(gh api user --jq .login)" = parkpyh ] || fail "GitHub에서 parkpyh 계정으로 전환하세요."
if ! gh api -i user 2>/dev/null | grep -i '^x-oauth-scopes:' | grep -qw workflow; then
 gh auth refresh -h github.com -s workflow
fi
relay_git(){ git -c credential.helper= -c 'credential.https://github.com.helper=!gh auth git-credential' "$@"; }
if [ ! -d .git ]; then
 [ ! -e .git ] || fail "독립 폴더에서 실행하세요."
 if gh repo view "$repo" >/dev/null 2>&1; then
  fail "이미 같은 이름의 저장소가 있어 덮어쓰지 않았어요. 최초 게시한 폴더에서 실행하세요."
 fi
 echo "$repo 공개 저장소를 만듭니다. 소스와 APK는 공개되고 테스트 서명 키는 Mac과 GitHub Actions Secrets에 저장됩니다."
 read -r -p "게시하려면 YES 입력 > " answer
 [ "$answer" = YES ] || exit 0
 git init -b main
 git remote add origin "$remote"
 git config relay.initializing true
fi
[ "$(git remote get-url origin)" = "$remote" ] || fail "origin 주소 확인 필요"
[ "$(git branch --show-current)" = main ] || fail "main 브랜치에서 실행하세요."
if [ "$(git config --get relay.initializing || true)" = true ]; then
 if [ "$(git config --get relay.created || true)" != true ]; then
  gh repo create "$repo" --public --description "Relay Beta for Android"
  git config relay.created true
 fi
 mkdir -p "$vault"
 if [ ! -f "$vault/relay.p12" ]; then
  tmp=$(mktemp -d)
  trap 'rm -rf "$tmp"' EXIT
  openssl rand -hex 28 > "$tmp/password"
  openssl req -x509 -newkey rsa:3072 -nodes -keyout "$tmp/key" -out "$tmp/cert" -days 10000 -subj /CN=RelayBeta
  openssl pkcs12 -export -in "$tmp/cert" -inkey "$tmp/key" -name relay -out "$tmp/relay.p12" -passout "file:$tmp/password"
  mv "$tmp/password" "$vault/password"
  mv "$tmp/relay.p12" "$vault/relay.p12"
 fi
 test -s "$vault/password"
 base64 < "$vault/relay.p12" | tr -d '\r\n' | gh secret set RELAY_KEYSTORE --repo "$repo"
 tr -d '\r\n' < "$vault/password" | gh secret set RELAY_PASSWORD --repo "$repo"
 git config relay.initializing false
fi
git config user.name parkpyh
git config user.email 58302946+parkpyh@users.noreply.github.com
git diff --cached --quiet || fail "이미 스테이징된 변경이 있어요. 먼저 검토하세요."
git add -- .gitignore .github/workflows/beta.yml AndroidManifest.xml Auth.java Main.java Updates.java LICENSE README.md Publish.command build.sh vendor.sh package.json package-lock.json test.py sample.pdf assets/app.js assets/files.js assets/ppt.js assets/doc.js assets/excel.js assets/zip.js assets/worker.mjs assets/pdf.mjs assets/style.css assets/index.html assets/NOTICE.txt res/drawable/icon.xml
if ! git diff --cached --quiet; then
 git diff --cached --stat
 git commit -m "Relay Beta $(date '+%Y-%m-%d %H:%M:%S')"
fi
relay_git push -u origin main
sha=$(git rev-parse HEAD)
echo "빌드 진행 화면 https://github.com/$repo/actions"
for i in {1..24}; do
 run=$(gh run list -R "$repo" --commit "$sha" --limit 1 --json databaseId --jq '.[0].databaseId // empty' || true)
 [ -z "$run" ] || break
 sleep 5
done
[ -n "$run" ] || fail "Actions 화면에서 빌드 상태를 확인하세요."
gh run watch "$run" -R "$repo" --exit-status --interval 8
echo "갤럭시에서 열기 https://github.com/$repo/releases/latest/download/Relay.apk"
open "https://github.com/$repo/releases/latest"
