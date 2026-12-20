    // ContactModel.ts:217-221 and ContactIndexer.ts:51 load the root ContactList of the user group.
    pub async fn velin_contacts(&self, user_group: &GeneratedId) -> Result<Vec<crate::entities::generated::tutanota::Contact>, ApiCallError> {
        use crate::entities::generated::{sys::RootInstance, tutanota::{Contact, ContactList}};
        let model = self.entity_client.resolve_server_type_ref(&ContactList::type_ref())?;
        let id = crate::id::id_tuple::IdTupleCustom { list_id: user_group.clone(), element_id: model.root_id.clone() };
        let root: RootInstance = self.load(&id).await?;
        if root._id.as_ref() != Some(&id) { return Err(ApiCallError::internal("Invalid contact list root".into())); }
        let list: ContactList = self.load(&root.reference).await?;
        if list._id.as_ref() != Some(&root.reference) || !list._errors.is_empty() {
            return Err(ApiCallError::internal("Invalid contact list root".into()));
        }
        self.load_all::<Contact>(&list.contacts, ListLoadDirection::ASC).await
    }

