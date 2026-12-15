begin;
insert into public.practice_areas(slug,title,description,display_order) values
 ('family','Family Law','Advice and representation for divorce, financial settlements and relationship disputes.',1),
 ('children','Children Law','Guidance on child arrangements, care proceedings and disputes between parents.',2),
 ('property-trusts','Property & Trusts','Advice and representation in property disputes, landlord and tenant matters, and related claims.',3),
 ('immigration','Immigration Law','Advice and representation on visas, asylum, immigration appeals and nationality matters.',4);
insert into public.chatbot_questions(question_key,question_text,input_type,options,display_order) values
 ('category','What area of law do you need assistance with?','CATEGORY','[]',1),
 ('description','Please briefly describe how we may assist you.','TEXT','[]',2),
 ('urgency','How soon would you like a response?','CHOICE','["Urgent","Within a few days","General enquiry"]',3),
 ('contact','How would you prefer to communicate with our team?','CHOICE','["Live Chat","Telephone","Video Consultation"]',4);
commit;
