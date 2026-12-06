#!/usr/bin/env bash
# Copies the pages that tabslite.com serves today from GitHub Pages (docs/, built by Jekyll) into
# the web app's build, so Firebase Hosting can serve them at the same URLs once tabslite.com moves
# there. Only the pages listed below are copied, and nothing in the web app's build is overwritten.
#
# Usage: add-docs-to-web.sh <jekyll _site dir> <web dist dir>
set -euo pipefail

site=${1:?jekyll site dir}
dist=${2:?web dist dir}

# source path in the Jekyll site -> path in the Hosting build
# - With cleanUrls, Hosting serves Privacy.html at /Privacy, like GitHub Pages does.
# - Only pages whose URLs must keep working are copied: the privacy policy and account deletion
#   pages (linked from the Play listing) and assetlinks.json (App Links verification). The
#   Acknowledgements page comes along because those pages link to it in their header. The old
#   landing page isn't copied: / is the web app's home page.
# - /sign-in/ isn't copied: the web app has its own sign-in page, which also hands links that the
#   Android app requested over to the app. 404.html isn't copied either: the web app handles every
#   other path, including /tab/* and /playlist/* links.
copies=(
  "Privacy.html:Privacy.html"
  "Acknowledgements.html:Acknowledgements.html"
  "delete-account/:delete-account/"
  ".well-known/assetlinks.json:.well-known/assetlinks.json"
  "img/:img/"
  "assets/css/:assets/css/"
  "assets/minima-social-icons.svg:assets/minima-social-icons.svg"
)

for pair in "${copies[@]}"; do
  from="$site/${pair%%:*}"
  to="$dist/${pair#*:}"
  if [[ ! -e "$from" ]]; then
    echo "::error::$from wasn't in the docs build" >&2
    exit 1
  fi
  if [[ -d "$from" ]]; then
    # refuse to replace any file the web app built
    while IFS= read -r -d '' file; do
      rel=${file#"$from"}
      if [[ -e "$to$rel" ]]; then
        echo "::error::${to#"$dist"}$rel exists in both the web app and the docs site" >&2
        exit 1
      fi
    done < <(find "$from" -type f -print0)
    mkdir -p "$to"
    cp -R "$from". "$to"
  else
    if [[ -e "$to" ]]; then
      echo "::error::${to#"$dist"} exists in both the web app and the docs site" >&2
      exit 1
    fi
    mkdir -p "$(dirname "$to")"
    cp "$from" "$to"
  fi
  echo "Added ${to#"$dist"}"
done
