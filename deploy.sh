#!/bin/sh

# 1. Always ensure we are in the project root
# cd /root/cinny-source || exit

echo "=> Compiling Code Nebula..."
npm run build

# If the build fails, stop the script immediately
if [ $? -ne 0 ]; then
    echo "Build failed! Check the errors above."
    exit 1
fi

echo "=> Backing up config.json..."
cp /usr/local/www/cinny/config.json /tmp/cinny-config.json

echo "=> Deploying to Nginx web root..."
rm -rf /usr/local/www/cinny/*
cp -R dist/* /usr/local/www/cinny/

echo "=> Restoring config.json..."
cp /tmp/cinny-config.json /usr/local/www/cinny/config.json

echo "=> Deployment complete! Hard refresh your browser."
