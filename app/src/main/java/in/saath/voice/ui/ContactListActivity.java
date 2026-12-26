package in.saath.voice.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.ui.TeachAnotherNameActivity;
import java.util.ArrayList;
import java.util.List;

public class ContactListActivity extends AppCompatActivity {
    private ContactRepository contactRepository;
    private ListView lvContacts;
    private TextView tvEmpty;
    private ContactAdapter adapter;
    private List<Contact> contacts = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contact_list);
        contactRepository = new ContactRepository(this);
        initViews();
        loadContacts();
    }

    private void initViews() {
        lvContacts = findViewById(R.id.lv_contacts);
        tvEmpty = findViewById(R.id.tv_empty);
        Button btnAdd = findViewById(R.id.btn_add_person);
        Button btnClear = findViewById(R.id.btn_clear_all);
        btnAdd.setOnClickListener(v -> showAddDialog());
        btnClear.setOnClickListener(v -> showClearDialog());
    }

    private void loadContacts() {
        contacts.clear();
        contacts.addAll(contactRepository.loadAll());
        adapter.notifyDataSetChanged();
        updateEmptyState();
    }

    private void updateEmptyState() {
        if (contacts.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            lvContacts.setVisibility(View.GONE);
        } else {
            tvEmpty.setVisibility(View.GONE);
            lvContacts.setVisibility(View.VISIBLE);
        }
    }

    private void showAddDialog() {
        LayoutInflater inflater = LayoutInflater.from(this);
        View dialogView = inflater.inflate(R.layout.dialog_contact_form, null);
        EditText etExact = dialogView.findViewById(R.id.et_exact_name);
        EditText etSpoken = dialogView.findViewById(R.id.et_spoken_name);
        EditText etHindi = dialogView.findViewById(R.id.et_hindi);
        EditText etBengali = dialogView.findViewById(R.id.et_bengali);
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.dialog_title_add)
               .setView(dialogView)
               .setPositiveButton(R.string.btn_save, (dialog, which) -> {
                   String exact = etExact.getText().toString().trim();
                   if (exact.isEmpty()) {
                       etExact.setError(getString(R.string.err_exact_name_required));
                       return;
                   }
                   Contact c = new Contact();
                   c.setExactName(exact);
                   c.setSpokenName(etSpoken.getText().toString().trim());
                   c.setHindiPronunciation(etHindi.getText().toString().trim());
                   c.setBengaliPronunciation(etBengali.getText().toString().trim());
                   contactRepository.save(c);
                   loadContacts();
               })
               .setNegativeButton(R.string.btn_cancel, null)
               .show();
    }

    private void showEditDialog(Contact contact) {
        LayoutInflater inflater = LayoutInflater.from(this);
        View dialogView = inflater.inflate(R.layout.dialog_contact_form, null);
        EditText etExact = dialogView.findViewById(R.id.et_exact_name);
        EditText etSpoken = dialogView.findViewById(R.id.et_spoken_name);
        EditText etHindi = dialogView.findViewById(R.id.et_hindi);
        EditText etBengali = dialogView.findViewById(R.id.et_bengali);
        etExact.setText(contact.getExactName());
        etSpoken.setText(contact.getSpokenName());
        etHindi.setText(contact.getHindiPronunciation());
        etBengali.setText(contact.getBengaliPronunciation());
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.dialog_title_edit)
               .setView(dialogView)
               .setPositiveButton(R.string.btn_save, (dialog, which) -> {
                   String exact = etExact.getText().toString().trim();
                   if (exact.isEmpty()) {
                       etExact.setError(getString(R.string.err_exact_name_required));
                       return;
                   }
                   contact.setExactName(exact);
                   contact.setSpokenName(etSpoken.getText().toString().trim());
                   contact.setHindiPronunciation(etHindi.getText().toString().trim());
                   contact.setBengaliPronunciation(etBengali.getText().toString().trim());
                   contactRepository.save(contact);
                   loadContacts();
               })
               .setNegativeButton(R.string.btn_cancel, null)
               .show();
    }

    private void showDeleteDialog(final Contact contact) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.dialog_title_delete)
               .setMessage(R.string.msg_confirm_delete)
               .setPositiveButton(R.string.btn_yes, (dialog, which) -> {
                   contactRepository.delete(contact.getId());
                   loadContacts();
               })
               .setNegativeButton(R.string.btn_cancel, null)
               .show();
    }

    private void showClearDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.dialog_title_clear)
               .setMessage(R.string.msg_confirm_clear)
               .setPositiveButton(R.string.btn_yes, (dialog, which) -> {
                   contactRepository.clear();
                   loadContacts();
               })
               .setNegativeButton(R.string.btn_cancel, null)
               .show();
    }

    private class ContactAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return contacts.size();
        }

        @Override
        public Object getItem(int position) {
            return contacts.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                convertView = LayoutInflater.from(ContactListActivity.this)
                        .inflate(R.layout.contact_item, parent, false);
                holder = new ViewHolder();
                holder.ivInitials = convertView.findViewById(R.id.iv_initials);
                holder.tvExact = convertView.findViewById(R.id.tv_exact_name);
                holder.tvSpoken = convertView.findViewById(R.id.tv_spoken_name);
                holder.tvHindi = convertView.findViewById(R.id.tv_hindi_pron);
                holder.tvBengali = convertView.findViewById(R.id.tv_bengali_pron);
                holder.btnEdit = convertView.findViewById(R.id.btn_edit);
                holder.btnTeach = convertView.findViewById(R.id.btn_teach);
                holder.btnDelete = convertView.findViewById(R.id.btn_delete);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }
            Contact c = contacts.get(position);
            holder.tvExact.setText(c.getExactName());
            holder.tvSpoken.setText(c.getSpokenName());
            holder.tvHindi.setText(c.getHindiPronunciation());
            holder.tvBengali.setText(c.getBengaliPronunciation());
            String initials = computeInitials(c.getExactName());
            holder.ivInitials.setImageResource(getInitialsDrawable(initials));
            holder.btnEdit.setOnClickListener(v -> showEditDialog(c));
            holder.btnTeach.setOnClickListener(v -> {
                Intent i = new Intent(ContactListActivity.this, TeachAnotherNameActivity.class);
                i.putExtra(TeachAnotherNameActivity.EXTRA_CONTACT_ID, c.getId());
                startActivity(i);
            });
            holder.btnDelete.setOnClickListener(v -> showDeleteDialog(c));
            return convertView;
        }

        private String computeInitials(String exact) {
            if (exact == null || exact.isEmpty()) return "?";
            String first = exact.trim();
            if (first.length() > 0) {
                char ch = first.charAt(0);
                if (Character.isLetter(ch)) {
                    return String.valueOf(Character.toUpperCase(ch));
                }
            }
            return "?";
        }

        private int getInitialsDrawable(String initials) {
            // Use a simple colored circle with text via a drawable? For simplicity,
            // we'll set the background color and rely on a future image. Here we just
            // use a generic icon.
            return android.R.drawable.ic_menu_gallery;
        }

        static class ViewHolder {
            ImageView ivInitials;
            TextView tvExact;
            TextView tvSpoken;
            TextView tvHindi;
            TextView tvBengali;
            Button btnEdit;
            Button btnTeach;
            Button btnDelete;
        }
    }
}
