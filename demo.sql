-- Выполняется только по желанию на отдельной учебной базе.
BEGIN;
INSERT INTO category(name) VALUES ('Велоспорт'),('Зимний спорт') ON CONFLICT DO NOTHING;
INSERT INTO tariff(name,rate,deposit) VALUES ('Стандарт',150.00,1000.00),('Горный',220.00,2000.00) ON CONFLICT DO NOTHING;
INSERT INTO model(name,category_id,tariff_id)
 SELECT v.name,c.id,t.id FROM (VALUES ('Велосипед городской','Велоспорт','Стандарт'),
 ('Лыжи беговые','Зимний спорт','Горный')) v(name,category,tariff)
 JOIN category c ON c.name=v.category JOIN tariff t ON t.name=v.tariff ON CONFLICT DO NOTHING;
INSERT INTO inventory(code,model_id,condition)
 SELECT v.code,m.id,v.state FROM (VALUES ('В-001','Велосипед городской','READY'),
 ('Л-001','Лыжи беговые','READY'),('Л-002','Лыжи беговые','REPAIR')) v(code,name,state)
 JOIN model m ON m.name=v.name ON CONFLICT DO NOTHING;
INSERT INTO customer(name,phone) SELECT 'Учебный клиент','+7 000 000-00-01'
 WHERE NOT EXISTS(SELECT 1 FROM customer WHERE name='Учебный клиент' AND phone='+7 000 000-00-01');
COMMIT;
