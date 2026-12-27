#!/bin/sh
# Rewrites the table of features in docs/features/README.md from the feature files.
# Usage: tools/update-feature-list.sh
set -eu
cd "$(dirname "$0")/../docs/features"
{
  sed '/^<!-- list start -->$/q' README.md
  printf '\n| Feature | Status | Release |\n|---|---|---|\n'
  awk '
    FNR == 1 { status = release = "" }
    /^status: / && !status { status = $2 }
    /^release: / && !release { release = $2 }
    /^# / {
      label = labels[status]
      if (!label || !release) { print FILENAME " needs a known status and a release" > "/dev/stderr"; exit 1 }
      printf "| [%s. %s](%s) | %s | %s |\n", substr(FILENAME, 1, 3), substr($0, 3), FILENAME, label, release
      nextfile
    }
    BEGIN {
      labels["idea"] = "💡 Idea"
      labels["ready"] = "📋 Ready to build"
      labels["needs-input"] = "❓ Waiting for the maintainer"
      labels["built"] = "🔨 Built, not fully tested"
      labels["qa-passed"] = "✅ Done"
      labels["qa-failed"] = "❌ Failed QA"
    }
  ' [0-9]*.md
  echo
  sed -n '/^<!-- list end -->$/,$p' README.md
} > README.md.new
mv README.md.new README.md
