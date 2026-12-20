
/// Mail addresses of one contact, read only. Velin keeps no other contact field.
#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct VelinContact {
    pub first_name: String,
    pub last_name: String,
    pub nickname: String,
    pub company: String,
    pub addresses: Vec<String>,
}

#[uniffi::export]
impl MailFacade {
    // ContactModel.ts:217-221; RecipientsSearchModel.ts matches contact names and mail addresses.
    pub async fn velin_contacts(&self) -> Result<Vec<VelinContact>, ApiCallError> {
        AssertUnwindSafe(async {
            let group = self.user_facade.get_user_group_id();
            Ok(velin_contact_records(self.crypto_entity_client.velin_contacts(&group).await?))
        })
        .catch_unwind()
        .await
        .unwrap_or_else(|_| Err(ApiCallError::internal("Velin contact read failed".into())))
    }
}

/// A contact that failed decryption is skipped, so a wrong name never appears beside an address.
fn velin_contact_records(contacts: Vec<crate::entities::generated::tutanota::Contact>) -> Vec<VelinContact> {
    contacts.into_iter().filter(|c| c._errors.is_empty()).filter_map(|c| {
        let addresses: Vec<String> = c.mailAddresses.iter().filter(|a| a._errors.is_empty())
            .map(|a| a.address.trim().to_owned()).filter(|a| !a.is_empty()).collect();
        if addresses.is_empty() { return None; }
        Some(VelinContact { first_name: c.firstName, last_name: c.lastName, nickname: c.nickname.unwrap_or_default(),
            company: c.company, addresses })
    }).collect()
}

#[cfg(test)]
mod velin_contact_tests {
    use super::*;
    use crate::entities::generated::tutanota::{Contact, ContactMailAddress};
    use crate::util::test_utils::create_test_entity;

    fn address(value: &str) -> ContactMailAddress {
        ContactMailAddress { address: value.to_owned(), ..create_test_entity() }
    }

    #[test]
    fn velin_contacts_keep_addresses_and_skip_failed_decryption() {
        let good = Contact { firstName: "Ada".into(), lastName: "Lovelace".into(), company: "".into(), nickname: None,
            mailAddresses: vec![address(" ada@example.com "), address("")], ..create_test_entity() };
        let mut broken = good.clone();
        broken._errors.insert("firstName".into(), crate::element_value::ElementValue::String("error".into()));
        let mut bad_address = good.clone();
        bad_address.mailAddresses[0]._errors.insert("address".into(), crate::element_value::ElementValue::String("error".into()));
        let no_address = Contact { mailAddresses: vec![], ..good.clone() };
        assert_eq!(velin_contact_records(vec![good, broken, bad_address, no_address]), vec![VelinContact {
            first_name: "Ada".into(), last_name: "Lovelace".into(), nickname: "".into(), company: "".into(),
            addresses: vec!["ada@example.com".into()],
        }]);
    }
}
