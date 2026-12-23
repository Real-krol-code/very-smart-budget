FROM nginx:1.27-alpine
COPY default.conf /etc/nginx/conf.d/default.conf
COPY openapi.yaml /usr/share/nginx/html/openapi.yaml
COPY index.html /usr/share/nginx/html/index.html
EXPOSE 80