#!/bin/sh
set -eu

active=/etc/nginx/routing/active.conf
if [ ! -e "$active" ]; then
  candidate=$(mktemp /etc/nginx/routing/init.XXXXXX)
  cp /etc/nginx/snippets/routing-default.conf "$candidate"
  chmod 0644 "$candidate"
  mv "$candidate" "$active"
fi
