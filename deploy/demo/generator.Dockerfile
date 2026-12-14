FROM python:3.12-alpine
WORKDIR /app
COPY generator/requirements.txt /app/generator/requirements.txt
RUN pip install --no-cache-dir -r /app/generator/requirements.txt
COPY generator /app/generator
CMD ["python", "-m", "generator.admin_server"]
