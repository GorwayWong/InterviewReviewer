cd frontend
npm run build
cd ..
docker compose build frontend
docker compose up -d frontend



cd backend
mvn -q -DskipTests package
cd ..
docker compose build backend
docker compose up -d backend